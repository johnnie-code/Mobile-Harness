package com.jarves.mh.cloudpc

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarves.mh.capabilities.AppCapabilities
import com.jarves.mh.connections.WorkspaceRecords
import com.jarves.mh.nex.NexStore
import com.jarves.mh.pocketforge.PocketforgeSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.util.UUID

data class HarnessAgent(val id: String, val name: String, val verified: Boolean, val login: String)
data class HarnessAccess(val inApp: String, val tools: String, val execution: String, val login: String)
fun harnessAccess(agent: HarnessAgent, proved: Boolean, attached: Boolean, installed: Boolean)=HarnessAccess(
    if(!agent.verified) "Unverified" else if(proved && attached && installed) "Session controls ready · execution unproved" else "Session UI · unavailable",
    if(agent.verified && proved && attached && installed) "Full registry offered · agent use unproved" else "None connected",
    "Cloud PC machine",agent.login)
fun harnessAgents(entries: List<CloudCliEntry>)=listOf(
    HarnessAgent("antigravity","Antigravity",true,"Provider login"),
    HarnessAgent("claude-code","Claude Code",true,"Account login"),
    HarnessAgent("deepseek","DeepSeek",true,"Provider login"),
)+entries.map { HarnessAgent(it.id,it.name,it.state=="available" && it.id!="ob1",it.data.getString("login").replace('_',' ')) }+HarnessAgent("antigravity-cli","Antigravity-CLI",false,"Unverified")

class HarnessEvents {
    private val seen=linkedSetOf<Pair<String,Long>>()
    @Synchronized fun accept(e: JSONObject): Boolean {
        val id=e.getString("session_id"); val n=e.getLong("seq")
        require(n>0)
        if(!seen.add(id to n)) return false
        if(seen.size>10000) seen.remove(seen.first())
        return true
    }
}
class HarnessSessions(app: Application): AndroidViewModel(app) {
    private val settings=PocketforgeSettings(app)
    private val api=CloudPcClient({settings.endpoint},{settings.token()})
    private val records=WorkspaceRecords.at(app.filesDir)
    val defaultChannel=settings.lastSessionId
    val agents=harnessAgents(CloudCliCatalog.load(app))
    val projects=NexStore.at(app.filesDir).list("projects")
    val status=MutableStateFlow("Not connected")
    val proved=MutableStateFlow(false)
    val attached=MutableStateFlow(false)
    val installed=MutableStateFlow(setOf<String>())
    val events=MutableStateFlow(records.rows("harness-events"))
    val sessions=MutableStateFlow(records.rows("harness-sessions"))
    private val dedup=HarnessEvents().apply { events.value.forEach { accept(it) } }
    private var socket: PcSocket?=null
    private var bridge: HarnessBridge?=null
    private var connection: Job?=null
    fun connect(channel: String, allowProof: Boolean) {
        require(runCatching { UUID.fromString(channel) }.isSuccess) { "Enter the Cloud PC session UUID" }
        disconnect()
        connection=viewModelScope.launch(Dispatchers.IO) {
            var backoff=1000L
            while(isActive) {
                try {
                    proved.value=api.status().optJSONObject("features")?.optBoolean("mcp_bridge")==true
                    check(proved.value || allowProof) { "Server has not proved MCP bridge. Use explicit proof connection to bootstrap; tools will be exposed." }
                    val lost=CompletableDeferred<Unit>()
                    val r=AppCapabilities.get(getApplication())
                    r.refreshTools()
                    var peerSocket: PcSocket?=null
                    var forbidden=false
                    lateinit var b: HarnessBridge
                    b=HarnessBridge(r,this,{peerSocket?.send(it)==true},{text,ready ->
                        status.value=text; attached.value=ready
                        if(listOf("auth_revoked","policy","replaced","4401").any { text.contains(it) }) { forbidden=true; lost.complete(Unit) }
                        if(ready) launch { try { val a=b.request("mh/health").optJSONArray("agents"); installed.value=if(a==null) emptySet() else (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optBoolean("installed") }.map { it.getString("id") }.toSet() } catch(_: Exception) { installed.value=emptySet() } }
                    },{e -> receive(e)},{code,reason -> peerSocket?.close(code,reason); lost.complete(Unit)})
                    bridge=b
                    peerSocket=api.socket("mcp",channel,{b.receive(it.toString())},{s -> if(s.startsWith("Disconnected") || s.startsWith("Invalid")) { b.disconnected(s); lost.complete(Unit) }})
                    socket=peerSocket
                    b.attach()
                    val changes=launch { while(isActive) {
                        delay(3000)
                        try { r.refreshTools(); proved.value=api.status().optJSONObject("features")?.optBoolean("mcp_bridge")==true; b.registryChanged() }
                        catch(e: CancellationException) { throw e }
                        catch(_: Exception) { proved.value=false; b.registryChanged() }
                    } }
                    try { lost.await() } finally { changes.cancel(); b.detach(); peerSocket?.close() }
                    if(forbidden) return@launch
                } catch(e: CancellationException) { throw e }
                catch(e: Exception) { status.value=e.message ?: "Connection failed"; attached.value=false; if(!proved.value && !allowProof) return@launch }
                delay(backoff+kotlin.random.Random.nextLong(250)); backoff=(backoff*2).coerceAtMost(30000)
            }
        }
    }
    @Synchronized private fun receive(e: JSONObject) {
        if(!dedup.accept(e)) return
        val row=JSONObject(e.toString()).put("id","${e.getString("session_id")}:${e.getLong("seq")}")
        if(row.toString().length>65000) row.put("text",row.optString("text").take(16000)).remove("data")
        records.put("harness-events",row); events.value=records.rows("harness-events")
    }
    fun saved(agent: String)=sessions.value.lastOrNull { it.optString("agent_id")==agent }?.optString("session_id").orEmpty()
    fun action(block: suspend (HarnessBridge)->Unit) { viewModelScope.launch(Dispatchers.IO) { try { block(checkNotNull(bridge) { "Connect bridge first" }) } catch(e: CancellationException) { throw e } catch(e: Exception) { status.value=e.message ?: "Request failed" } } }
    fun start(agent: String, prompt: String, model: String, project: String, cwd: String, resume: String) = action { b ->
        require(prompt.isNotBlank()); require(project.isBlank() || projects.any { it.getString("id")==project })
        val p=JSONObject().put("agent_id",agent).put("prompt",prompt)
        listOf("model" to model,"project_id" to project,"cwd" to cwd,"resume_session" to resume).forEach { (k,v) -> if(v.isNotBlank()) p.put(k,v) }
        val result=b.request("mh/session.start",p)
        records.put("harness-sessions",JSONObject(result.toString()).put("id",result.getString("session_id")).put("project_id",project))
        sessions.value=records.rows("harness-sessions")
    }
    fun listSessions()=action { b ->
        val rows=b.request("mh/session.list").getJSONArray("sessions")
        for(i in 0 until rows.length()) { val row=rows.getJSONObject(i); records.put("harness-sessions",JSONObject(row.toString()).put("id",row.getString("session_id"))) }
        sessions.value=records.rows("harness-sessions")
    }
    fun stop(id: String)=action { it.request("mh/session.stop",JSONObject().put("session_id",id)) }
    fun history(id: String)=action { b ->
        var cursor=""
        do { val p=JSONObject().put("session_id",id).put("limit",100); if(cursor.isNotBlank()) p.put("cursor",cursor)
            val result=b.request("mh/session.history",p); val rows=result.getJSONArray("events")
            for(i in 0 until rows.length()) receive(rows.getJSONObject(i))
            val next=result.optString("next_cursor"); check(next.isBlank() || next!=cursor) { "History cursor did not advance" }; cursor=next
        } while(cursor.isNotBlank())
    }
    fun disconnect() { connection?.cancel(); connection=null; bridge?.detach(); socket?.close(); attached.value=false }
    override fun onCleared() { disconnect() }
}
