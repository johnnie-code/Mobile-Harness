package com.jarves.mh.cloudpc

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jarves.mh.connections.WorkspaceRecords
import com.jarves.mh.pocketforge.PocketforgeSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

data class PcState(
    val status: JSONObject = JSONObject().put("state","unknown"), val connection: String = "Not connected",
    val error: String = "", val desktop: Boolean = false, val image: Bitmap? = null,
    val desktopConnection: String = "Not connected", val terminalConnection: String = "Detached",
    val terminal: String = "", val jobs: String = "", val log: String = "", val restarted: Boolean = false,
)
class CloudPcModel(app: Application): AndroidViewModel(app) {
    private val settings=PocketforgeSettings(app)
    val api: CloudPcApi=CloudPcClient({settings.endpoint},{settings.token()})
    private val records=WorkspaceRecords.at(app.filesDir)
    private val session=records.rows("cloudpc").firstOrNull() ?: JSONObject().put("id","sessions")
        .put("desktop",UUID.randomUUID().toString()).put("terminal",UUID.randomUUID().toString()).also { records.put("cloudpc",it) }
    private val mutable=MutableStateFlow(PcState())
    val state=mutable.asStateFlow()
    private val lock=Any()
    private fun update(block: (PcState)->PcState) { synchronized(lock) { mutable.value=block(mutable.value) } }
    private var desktopJob: Job?=null; private var terminalJob: Job?=null
    private var desktopSocket: PcSocket?=null; private var terminalSocket: PcSocket?=null
    private val framebuffer=PcFramebuffer()
    init {
        viewModelScope.launch(Dispatchers.IO) {
            var backoff=1000L
            while(isActive) {
                try {
                    api.events(session.optString("event"),{ isActive }) { id,event ->
                        if(id.isNotBlank()) { session.put("event",id); records.put("cloudpc",session) }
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
                val identity=status.optString("machine_id")+":"+status.optString("ready_at")
                val old=session.optString("identity")
                val restarted=old.isNotBlank() && old!=identity
                if(identity!=":") { session.put("identity",identity); withContext(Dispatchers.IO) { records.put("cloudpc",session) } }
                update { it.copy(status=status,connection="Connected",error="",restarted=it.restarted || restarted) }
                if(restarted) { desktopSocket?.close(); terminalSocket?.close() }
                retry=1000; delay(3000)
            } catch(e: CancellationException) { throw e }
            catch(e: Exception) { update { it.copy(connection="Disconnected · retrying",error=e.message.orEmpty()) }; delay(retry); retry=(retry*2).coerceAtMost(30000) }
        }
    } }
    fun action(action: String)=run { withContext(Dispatchers.IO) { api.control(action) }; update { it.copy(connection="Transition requested: $action") } }
    fun run(block: suspend ()->Unit)=viewModelScope.launch { try { block() } catch(e: CancellationException) { throw e } catch(e: Exception) { update { it.copy(error=e.message ?: "Operation failed") } } }
    fun openDesktop() { update { it.copy(desktop=true) }; if(desktopJob?.isActive!=true) desktopJob=connect("desktop") }
    fun exitDesktop() { update { it.copy(desktop=false) }; desktopJob?.cancel(); desktopJob=null; desktopSocket?.close(); desktopSocket=null }
    fun attachTerminal() { if(terminalJob?.isActive!=true) terminalJob=connect("terminal") }
    fun detachTerminal() { terminalSocket?.send(JSONObject().put("type","detach")); terminalJob?.cancel(); terminalJob=null; terminalSocket?.close(); terminalSocket=null; update { it.copy(terminalConnection="Detached · session retained") } }
    private fun connect(kind: String)=viewModelScope.launch {
        var backoff=1000L
        while(isActive) {
            val lost=CompletableDeferred<Unit>()
            val socket=try { api.socket(kind,session.getString(kind),{ frame ->
                if(kind=="desktop") {
                    when(frame.optString("type")) {
                        "disconnected" -> { update { it.copy(desktopConnection="Disconnected: ${frame.optString("reason")}") }; lost.complete(Unit) }
                        "connected" -> { val image=framebuffer.apply(frame); update { it.copy(desktopConnection="Connected",image=image) } }
                        "clipboard", "pong" -> Unit
                        else -> { val image=framebuffer.apply(frame); update { it.copy(image=image) } }
                    }
                } else when(frame.optString("type")) {
                    "stdout" -> update { it.copy(terminal=(it.terminal+frame.optString("data")).takeLast(262144)) }
                    "exit" -> { update { it.copy(terminalConnection="Exited: ${frame.optInt("code")}") }; lost.complete(Unit) }
                    "state" -> update { it.copy(terminalConnection=frame.optString("state")) }
                }
            },{ connection ->
                update { if(kind=="desktop") it.copy(desktopConnection=connection) else it.copy(terminalConnection=connection) }
                if(connection.startsWith("Disconnected") || connection.startsWith("Invalid")) lost.complete(Unit)
            }) } catch(e: Exception) { update { it.copy(error=e.message.orEmpty()) }; delay(backoff); backoff=(backoff*2).coerceAtMost(30000); continue }
            if(kind=="desktop") desktopSocket=socket else terminalSocket=socket
            val ping=launch { while(isActive) { delay(15000); socket.send(JSONObject().put("type","ping")) } }
            try { lost.await() } finally { ping.cancel(); socket.send(JSONObject().put("type","detach")); socket.close() }
            delay(backoff); backoff=(backoff*2).coerceAtMost(30000)
        }
    }
    fun desktop(frame: JSONObject) { if(desktopSocket?.send(frame)!=true) update { it.copy(error="Desktop is disconnected; input was not delivered") } }
    fun terminal(frame: JSONObject) { if(terminalSocket?.send(frame)!=true) update { it.copy(error="Attach terminal before sending input") } }
    suspend fun execute(cmd: String, cwd: String=""): String {
        val body=JSONObject().put("cmd",cmd).put("timeout_ms",30000).put("tty",false)
        if(cwd.isNotBlank()) body.put("cwd",cwd)
        return withContext(Dispatchers.IO) { api.exec(body).getString("job_id") }
    }
    /** Utility operations submit a job and poll; a disconnected viewer never cancels the job. */
    suspend fun result(cmd: String): String {
        val id=execute(cmd)
        return withTimeout(60000) {
            var output=""; var cursor=""
            while(true) {
                val r=withContext(Dispatchers.IO) { api.job(id,cursor) }
                output=(output+r.optString("stdout",r.optString("output"))).takeLast(1500000)
                cursor=r.optString("next_since",cursor)
                if(r.optString("state",r.optString("status")) in setOf("completed","succeeded","failed","cancelled","exited")) {
                    check(r.optInt("exit_code",0)==0 && r.optString("state")!="failed") { "Cloud job failed: ${r.optString("stderr").take(300)}" }
                    return@withTimeout output
                }
                delay(1000)
            }
            @Suppress("UNREACHABLE_CODE") ""
        }
    }
    fun submit(cmd: String,cwd: String)=run {
        val id=execute(cmd,cwd); session.put("job",id); withContext(Dispatchers.IO) { records.put("cloudpc",session) }; follow(id)
    }
    suspend fun follow(id: String) { val result=withContext(Dispatchers.IO) { api.job(id) }; update { it.copy(log=result.toString(2)) } }
    fun refreshJobs()=run { val jobs=withContext(Dispatchers.IO) { api.jobs() }; update { it.copy(jobs=jobs.toString(2)) }; session.optString("job").takeIf { it.isNotBlank() }?.let { follow(it) } }
    override fun onCleared() { desktopSocket?.close(); terminalSocket?.send(JSONObject().put("type","detach")); terminalSocket?.close() }
}
