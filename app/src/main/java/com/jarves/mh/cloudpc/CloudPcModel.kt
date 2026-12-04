package com.jarves.mh.cloudpc

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarves.mh.pocketforge.DeviceLedger
import com.jarves.mh.pocketforge.PocketforgeSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

data class CliOperation(val message: String = "", val busy: Boolean = false, val failed: Boolean = false, val diagnostic: String = "")

data class PcState(
    val status: JSONObject = JSONObject().put("state","unknown"), val connection: String = "Not connected",
    val serverUrl: String = "", val reachability: String = "Checking", val actionResult: String = "", val needsKey: Boolean = false,
    val cliOperations: Map<String, CliOperation> = emptyMap(),
    val actionStage: Int = 0, val actionBusy: Boolean = false,
    val pendingDesktop: Boolean = false, val lastAction: String = "", val actionFailed: Boolean = false, val diagnostic: String = "",
    val error: String = "", val desktop: Boolean = false, val image: Bitmap? = null,
    val desktopConnection: String = "Not connected", val terminalConnection: String = "Detached",
    val terminal: String = "", val clipboard: String = "", val jobs: String = "", val log: String = "", val restarted: Boolean = false,
)
class CloudPcModel(app: Application): AndroidViewModel(app) {
    private val settings=PocketforgeSettings(app)
    val api: CloudPcApi=CloudPcClient({settings.endpoint},{settings.token()})
    private val records=DeviceLedger.at(app.filesDir)
    private val session=records.rows("cloudpc").firstOrNull() ?: JSONObject().put("id","sessions")
        .put("desktop",UUID.randomUUID().toString()).put("terminal",UUID.randomUUID().toString()).also { records.saveCloudPcSession(it) }
    private fun saved(key: String): String = synchronized(session) { session.optString(key) }
    private fun save(key: String,value: String) = synchronized(session) { session.put(key,value); records.saveCloudPcSession(JSONObject(session.toString())) }
    private val mutable=MutableStateFlow(PcState(serverUrl=effectiveCloudPcUrl(settings.endpoint),needsKey=!settings.hasToken()))
    val state=mutable.asStateFlow()
    private val lock=Any()
    private fun update(block: (PcState)->PcState) { synchronized(lock) { mutable.value=block(mutable.value) } }
    private var desktopOpenJob: Job?=null
    private var desktopJob: Job?=null; private var terminalJob: Job?=null
    private var desktopSocket: PcSocket?=null; private var terminalSocket: PcSocket?=null
    private val framebuffer=PcFramebuffer()
    init {
        viewModelScope.launch(Dispatchers.IO) {
            var backoff=1000L
            while(isActive) {
                try {
                    api.events(saved("event"),{ isActive }) { id,event ->
                        if(id.isNotBlank()) { save("event",id) }
                        if(event.has("state")) update { it.copy(status=JSONObject(it.status.toString()).apply { event.keys().forEach { key -> put(key,event.get(key)) } }) }
                    }
                    backoff=1000
                } catch(e: CancellationException) { throw e } catch(_: Exception) { /* status polling stays available */ }
                delay(backoff); backoff=(backoff*2).coerceAtMost(30000)
            }
        }
        viewModelScope.launch {
        var retry=1000L
        while(isActive) {
            try {
                val status=withContext(Dispatchers.IO) { api.status() }
                val old=saved("identity")
                val machine=status.optString("machine_id"); val ready=status.optString("ready_at")
                val identity=if(machine.isNotBlank() && ready.isNotBlank()) "$machine:$ready" else old
                val restarted=old.isNotBlank() && old!=identity
                if(identity.isNotBlank()) { withContext(Dispatchers.IO) { save("identity",identity) } }
                update { it.copy(status=status,connection="Connected",serverUrl=effectiveCloudPcUrl(settings.endpoint),reachability="Reachable",needsKey=!settings.hasToken(),restarted=it.restarted || restarted) }
                if(restarted) { desktopSocket?.close(); terminalSocket?.close() }
                if(mutable.value.pendingDesktop) {
                    if(pcDesktopReady(status)) openDesktop()
                    else if(status.optString("state") in setOf("failed","error")) update { it.copy(pendingDesktop=false,error="The machine could not start. Review its status, then choose Open desktop to try again.") }
                }
                retry=1000; delay(3000)
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { update { it.copy(serverUrl=effectiveCloudPcUrl(settings.endpoint),reachability=pcConnectionLabel(e),needsKey=!settings.hasToken() || (e is PcHttpFailure && e.status in setOf(401,403)),pendingDesktop=false,connection="Disconnected · retrying",diagnostic=redact(e.message.orEmpty())) }; delay(retry); retry=(retry*2).coerceAtMost(30000) }
        }
    } }
    fun saveConnection(url: String,key: String) { settings.endpoint=url; if(key.isNotBlank()) settings.saveToken(key); update { it.copy(serverUrl=effectiveCloudPcUrl(settings.endpoint),needsKey=!settings.hasToken(),reachability="Checking") } }
    fun action(action: String)=viewModelScope.launch {
        if(mutable.value.actionBusy) return@launch
        if(action in setOf("stop","restart")) update { it.copy(pendingDesktop=false) }
        update { it.copy(actionResult="Requesting $action…",lastAction=action,actionFailed=false,diagnostic="",error="",actionStage=1,actionBusy=true) }
        try {
            val result=withContext(Dispatchers.IO) { api.control(action) }
            update { it.copy(actionStage=2,actionBusy=false,actionResult="Server responded to $action request. Refreshing machine status…",diagnostic=redact(pcActionResult(action,result)),reachability="Reachable",serverUrl=effectiveCloudPcUrl(settings.endpoint)) }
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) { update { it.copy(actionStage=2,actionBusy=false,pendingDesktop=false,actionFailed=true,actionResult="Couldn’t $action the machine. Check your connection and try again.",diagnostic=redact(e.message.orEmpty()),reachability=pcConnectionLabel(e),serverUrl=effectiveCloudPcUrl(settings.endpoint),needsKey=!settings.hasToken() || (e is PcHttpFailure && e.status in setOf(401,403))) } }
    }
    private fun redact(value: String): String = redactPcDiagnostic(value, settings.token())
    fun requestDesktop() {
        if(mutable.value.pendingDesktop || mutable.value.actionBusy) return
        if(pcDesktopReady(mutable.value.status)) openDesktop()
        else {
            update { it.copy(pendingDesktop=true) }; action("start")
            desktopOpenJob?.cancel()
            desktopOpenJob=viewModelScope.launch {
                delay(120_000)
                update { if(it.pendingDesktop) it.copy(pendingDesktop=false,error="The machine is taking longer than expected. Check its status and choose Open desktop to try again.") else it }
            }
        }
    }
    fun cancelDesktopOpen() { desktopOpenJob?.cancel(); update { it.copy(pendingDesktop=false) } }
    fun run(block: suspend ()->Unit)=viewModelScope.launch { try { update { it.copy(error="") }; block() } catch(e: CancellationException) { throw e } catch(e: Exception) { update { it.copy(error="Cloud PC operation failed. Check the connection and try the action again.",diagnostic=redact(e.message.orEmpty())) } } }
    fun runCli(id: String, block: suspend ((String) -> Unit) -> Unit) {
        if (mutable.value.cliOperations.values.any { it.busy }) return
        fun publish(value: CliOperation) = update { it.copy(cliOperations=it.cliOperations + (id to value)) }
        publish(CliOperation("Checking Cloud PC…", busy=true))
        viewModelScope.launch {
            try {
                block { publish(CliOperation(it, busy=true)) }
                publish(mutable.value.cliOperations.getValue(id).copy(busy=false))
            } catch (e: CancellationException) {
                publish(CliOperation("Request stopped. Check Agent jobs before retrying an installation.", failed=true))
                throw e
            } catch (e: Exception) {
                var diagnostic=e.message.orEmpty()
                settings.token()?.takeIf { it.isNotBlank() }?.let { diagnostic=diagnostic.replace(it,"[redacted]") }
                diagnostic=diagnostic.replace(Regex("(?i)(Bearer |api[_-]?key[=: ]+|token[=: ]+)[^\\s]+"),"$1[redacted]")
                publish(CliOperation("Couldn’t open the agent. Check your Cloud PC connection and try again.", failed=true,
                    diagnostic=diagnostic.takeLast(4000)))
            }
        }
    }
    fun openDesktop() { desktopOpenJob?.cancel(); update { it.copy(desktop=true,pendingDesktop=false) }; if(desktopJob?.isActive!=true) desktopJob=connect("desktop") }
    fun exitDesktop() { update { it.copy(desktop=false) }; desktopJob?.cancel(); desktopJob=null; desktopSocket?.close(); desktopSocket=null }
    fun attachTerminal() { if(terminalJob?.isActive!=true) terminalJob=connect("terminal") }
    fun detachTerminal() { terminalSocket?.send(JSONObject().put("type","detach")); terminalJob?.cancel(); terminalJob=null; terminalSocket?.close(); terminalSocket=null; update { it.copy(terminalConnection="Detached · session retained") } }
    fun openCliTerminal(agent: CloudCliAgent, login: Boolean) {
        detachTerminal()
        // A fresh PTY attaches the retained tmux agent; never inject a command into an unknown shell.
        val id=UUID.randomUUID().toString()
        save("cli-${agent.entry.id}",id)
        terminalJob=connect("terminal",id,cliTerminalAttachment(agent.terminalCommand(login)) {})
    }
    private fun connect(kind: String, sessionId: String=saved(kind), attached: (PcSocket)->Unit = {})=viewModelScope.launch {
        maintainPcSession(api,kind,sessionId,{ frame ->
            if(kind=="desktop") when(frame.optString("type")) {
                "disconnected" -> update { it.copy(desktopConnection="Disconnected: ${frame.optString("reason")}") }
                "connected" -> { framebuffer.apply(frame); update { it.copy(desktopConnection="Connected",image=null) } }
                "clipboard" -> update { it.copy(clipboard=frame.optString("text").take(65536)) }
                "pong" -> Unit
                "frame", "resolution" -> { val image=framebuffer.apply(frame); update { it.copy(image=image) } }
            } else when(frame.optString("type")) {
                "stdout" -> update { it.copy(terminal=(it.terminal+frame.optString("data")).takeLast(262144)) }
                "exit" -> update { it.copy(terminalConnection="Exited: ${frame.optInt("code")}") }
                "state" -> update { it.copy(terminalConnection=frame.optString("state")) }
            }
        },{ connection ->
            update { if(kind=="desktop") it.copy(desktopConnection=connection) else it.copy(terminalConnection=connection) }
        },{ socket -> if(kind=="desktop") desktopSocket=socket else terminalSocket=socket; attached(socket) })
    }
    fun desktop(frame: JSONObject) { if(desktopSocket?.send(frame)!=true) update { it.copy(error="Desktop is disconnected; input was not delivered") } }
    fun terminal(frame: JSONObject) { if(terminalSocket?.send(frame)!=true) update { it.copy(error="Attach terminal before sending input") } }
    suspend fun execute(cmd: String, cwd: String="", timeoutMs: Long=30000): String {
        val body=JSONObject().put("cmd",cmd).put("timeout_ms",timeoutMs).put("tty",false)
        if(cwd.isNotBlank()) body.put("cwd",cwd)
        return withContext(Dispatchers.IO) { api.exec(body).getString("job_id") }
    }
    /** Utility operations submit a job and poll; a disconnected viewer never cancels the job. */
    suspend fun result(cmd: String): String {
        val id=execute(cmd)
        return try { withTimeout(60000) {
            var output=""; var cursor=""; var stderr=""
            while(true) {
                val r=withContext(Dispatchers.IO) { api.job(id,cursor) }
                check(!r.optBoolean("truncated")) { "Cloud job output was truncated; narrow the operation" }
                val chunks=r.getJSONArray("chunks")
                for(i in 0 until chunks.length()) {
                    val chunk=chunks.getJSONObject(i)
                    if(chunk.getString("stream")=="stdout") output+=chunk.getString("data") else stderr=(stderr+chunk.getString("data")).takeLast(4096)
                }
                check(output.length<=1500000) { "Cloud job exceeds output limit" }
                cursor=r.get("cursor").toString()
                if(r.getString("state") in setOf("completed","failed","cancelled")) {
                    check(r.getString("state")=="completed" && r.optInt("exit_code",-1)==0) { "Cloud job $id ${r.getString("state")}: ${stderr.take(300)}" }
                    return@withTimeout output
                }
                delay(1000)
            }
            @Suppress("UNREACHABLE_CODE") ""
        } } catch(e: TimeoutCancellationException) { throw IllegalStateException("Cloud job $id did not finish within 60 seconds; it may still be running. Check Agent jobs.") }
    }
    suspend fun upload(path: String,bytes: ByteArray) {
        require(bytes.size<=CloudPcTools.LIMIT) { "Upload exceeds 512 KiB" }
        val transfer=UUID.randomUUID().toString()
        val offsets=if(bytes.isEmpty()) listOf(0) else (bytes.indices step 32768).toList()
        for(offset in offsets) {
            val end=(offset+32768).coerceAtMost(bytes.size)
            val args=JSONObject().put("path",path).put("transfer",transfer).put("offset",offset).put("final",end==bytes.size)
                .put("data",android.util.Base64.encodeToString(bytes.copyOfRange(offset,end),android.util.Base64.NO_WRAP))
            result(CloudPcTools.command("write_chunk",args))
        }
    }
    fun submit(cmd: String,cwd: String)=run {
        val id=execute(cmd,cwd,3600000); withContext(Dispatchers.IO) { save("job",id) }; follow(id)
    }
    private var following=""
    private var logCursor=""
    fun selectJob(id: String)=run { withContext(Dispatchers.IO) { save("job",id) }; follow(id) }
    suspend fun follow(id: String) {
        if(following!=id) { following=id; logCursor=""; update { it.copy(log="") } }
        val result=withContext(Dispatchers.IO) { api.job(id,logCursor) }
        val chunks=result.getJSONArray("chunks"); val text=StringBuilder()
        for(i in 0 until chunks.length()) { val c=chunks.getJSONObject(i); text.append(c.getString("data")) }
        logCursor=result.get("cursor").toString()
        update { it.copy(log=(it.log+text).takeLast(262144)) }
    }
    fun refreshJobs()=run { val jobs=withContext(Dispatchers.IO) { api.jobs() }; update { it.copy(jobs=jobs.toString(2)) }; saved("job").takeIf { it.isNotBlank() }?.let { follow(it) } }
    override fun onCleared() { desktopSocket?.close(); terminalSocket?.send(JSONObject().put("type","detach")); terminalSocket?.close() }
}
