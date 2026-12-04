package com.jarves.mh.phone

import android.content.Context
import com.jarves.mh.capabilities.AgentToolSessions
import com.jarves.mh.plugins.CapabilityCaller
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal data class PhoneConsent(val id: String,val actor: PhoneActor,val operation: String,val arguments: String)
/** Phone permissions are separate from the agent's generic app-tools switch. */
internal class PhoneControlGate internal constructor(private val context: Context) {
    private val prefs=context.getSharedPreferences("phone-control",0)
    private val audit=android.util.AtomicFile(File(context.filesDir,"phone-control/audit.json"))
    private val policy=PhoneGrantPolicy({a,o->prefs.getBoolean("allow:$a:$o",false)}, {a,o,v->check(prefs.edit().putBoolean("allow:$a:$o",v).commit())})
    private val mutable=MutableStateFlow<List<PhoneConsent>>(emptyList())
    val pending=mutable.asStateFlow()
    private val answers=mutableMapOf<String,CompletableDeferred<PhoneDecision>>()
    var enabled: Boolean
        get()=prefs.getBoolean("enabled",false)
        set(value) {check(prefs.edit().putBoolean("enabled",value).commit());if(!value) synchronized(this) {answers.values.forEach {it.complete(PhoneDecision.DENY)}}}
    val auditError get()=prefs.getBoolean("audit-error",false)
    fun grants(): List<Pair<String,String>> = (prefs.all.filter {it.key.startsWith("allow:") && it.value==true}.keys.map {it.removePrefix("allow:").substringBefore(':') to it.substringAfterLast(':')} + policy.sessionGrants().map {it.first to it.third}).distinct()
    @Synchronized private fun endSession(id: String) {
        policy.endSession(id)
        mutable.value.filter {it.actor.session==id}.forEach {answers[it.id]?.complete(PhoneDecision.DENY)}
    }
    fun revoke(agent: String,operation: String)=policy.revoke(agent,operation)
    @Synchronized fun decide(id: String,decision: PhoneDecision) {
        val request=mutable.value.firstOrNull {it.id==id} ?: return
        if(decision==PhoneDecision.SESSION && request.actor.session==null)return
        answers[id]?.complete(decision)
    }
    suspend fun <T> run(operation: String,arguments: JSONObject,execute: suspend ()->T): T {
        val caller=currentCoroutineContext()[CapabilityCaller] ?: error("Phone control requires an authenticated agent connection.")
        val actor=PhoneActor(checkNotNull(caller.agent) {"Phone control requires an authenticated agent identity."},caller.session)
        try {
            check(enabled) {"Phone control is off. Enable it in Settings → Phone control, then retry."}
            if(!policy.allowed(actor,operation)) {
                val request=PhoneConsent(UUID.randomUUID().toString(),actor,operation,arguments.toString(2))
                val answer=CompletableDeferred<PhoneDecision>()
                synchronized(this) {answers[request.id]=answer;mutable.value=mutable.value+request}
                val decision=try {withTimeoutOrNull(45_000) {answer.await()} ?: error("Phone permission expired. Open kage, ask the owner and retry.")}
                    finally {synchronized(this) {answers.remove(request.id);mutable.value=mutable.value.filterNot {it.id==request.id}}}
                check(decision!=PhoneDecision.DENY) {"Phone action denied. Ask the owner before retrying."}
                check(enabled && com.jarves.mh.capabilities.AgentToolAccess.transportEnabled(context,actor.agent) && (actor.session==null || AgentToolSessions.active(actor.session,com.jarves.mh.data.ApiKeyVault(context).get(com.jarves.mh.capabilities.AgentToolAccess.TOKEN).orEmpty()))) {"Phone access or this runtime session was revoked. Retry from a current run."}
                policy.remember(actor,operation,decision)
            }
            check(enabled && com.jarves.mh.capabilities.AgentToolAccess.transportEnabled(context,actor.agent) && (actor.session==null || AgentToolSessions.active(actor.session,com.jarves.mh.data.ApiKeyVault(context).get(com.jarves.mh.capabilities.AgentToolAccess.TOKEN).orEmpty()))) {"Phone access or this runtime session was revoked."}
            // Write authorization before side effects. A failed post-action audit must never
            // turn an already submitted SMS/call into an apparent retryable execution failure.
            record(actor.agent,operation,"authorized; execution pending")
            val result=execute()
            runCatching {record(actor.agent,operation,"submitted")}.onFailure {prefs.edit().putBoolean("audit-error",true).apply()}
            return result
        } catch(e: CancellationException) {runCatching {record(actor.agent,operation,"cancelled or consent timed out")};throw e}
        catch(e: Exception) {runCatching {record(actor.agent,operation,"denied or failed")};throw e}
    }
    private fun readAudit(): JSONArray = if(audit.baseFile.isFile || File(audit.baseFile.path+".bak").isFile) JSONArray(audit.openRead().bufferedReader().use {it.readText()}) else JSONArray()
    @Synchronized fun history(): JSONArray = runCatching {readAudit()}.getOrElse {prefs.edit().putBoolean("audit-error",true).apply();JSONArray()}
    @Synchronized fun archiveAudit() {
        val archive=File(audit.baseFile.parentFile,"archives/${System.currentTimeMillis()}-${UUID.randomUUID()}").apply {check(mkdirs())}
        listOf("audit.json","audit.json.bak","audit.json.new").forEach {name->File(audit.baseFile.parentFile,name).takeIf {it.isFile}?.copyTo(File(archive,name))}
        audit.delete()
        check(prefs.edit().putBoolean("audit-error",false).commit())
    }
    @Synchronized private fun record(agent: String,operation: String,outcome: String) {
        val rows=readAudit();val next=JSONArray()
        for(i in maxOf(0,rows.length()-199) until rows.length())next.put(rows.getJSONObject(i))
        next.put(JSONObject().put("at",System.currentTimeMillis()).put("agent",agent).put("operation",operation).put("outcome",outcome))
        audit.baseFile.parentFile!!.mkdirs()
        val stream=audit.startWrite()
        try {stream.write(next.toString().toByteArray());audit.finishWrite(stream)} catch(e: Exception) {audit.failWrite(stream);throw e}
    }
    companion object {
        internal fun sessionClosed(id: String) {instance?.endSession(id)}
        @Volatile private var instance: PhoneControlGate?=null
        fun get(context: Context)=instance ?: synchronized(this) {instance ?: PhoneControlGate(context.applicationContext).also {instance=it}}
    }
}
