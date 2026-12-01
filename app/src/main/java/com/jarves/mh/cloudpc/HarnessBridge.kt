package com.jarves.mh.cloudpc

import com.jarves.mh.capabilities.CapabilityRegistry
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Reverse MCP v1. The registry instance is shared with the local harness transports. */
class HarnessBridge(
    private val registry: CapabilityRegistry,
    private val scope: CoroutineScope,
    private val send: (JSONObject)->Boolean,
    private val state: (String, Boolean)->Unit,
    private val event: (JSONObject)->Unit,
    private val close: (Int, String)->Unit = { _, _ -> },
) {
    private val pending=ConcurrentHashMap<String,CompletableDeferred<JSONObject>>()
    private val active=ConcurrentHashMap<String,Job>()
    private val ids=AtomicLong()
    private var inflight=32
    private var frameBytes=1048576
    private var timeout=60000L
    private var ready=false
    private var signature=""
    fun attach() { emit(JSONObject().put("v",1).put("type","attach").put("role","app")
        .put("capabilities",JSONArray(listOf("mh/session.start","tools/host")))
        .put("client",JSONObject().put("name","mobile-harness").put("version","1.0.22"))) }
    private fun emit(frame: JSONObject): Boolean {
        if(frame.toString().toByteArray(Charsets.UTF_8).size>frameBytes) { close(1009,"frame limit"); return false }
        return send(frame)
    }
    private fun rpc(msg: JSONObject)=emit(JSONObject().put("v",1).put("type","jrpc").put("msg",msg))
    private fun notification(method: String, params: JSONObject)=rpc(JSONObject().put("jsonrpc","2.0").put("method",method).put("params",params))
    fun registryChanged() {
        val current=registry.tools().toString()
        if(current!=signature) { signature=current; notification("notifications/tools/list_changed",JSONObject()) }
    }
    suspend fun request(method: String, params: JSONObject=JSONObject()): JSONObject {
        check(ready) { "Machine bridge is not attached" }
        val id="app-${ids.incrementAndGet()}"; val result=CompletableDeferred<JSONObject>()
        synchronized(pending) { check(pending.size<inflight) { "bridge_busy" }; pending[id]=result }
        try {
            check(rpc(JSONObject().put("jsonrpc","2.0").put("id",id).put("method",method).put("params",params))) { "Bridge disconnected" }
            return withTimeout(timeout) { result.await() }
        } finally { pending.remove(id) }
    }
    fun disconnected(reason: String) {
        ready=false; pending.values.forEach { it.completeExceptionally(IllegalStateException(reason)) }; pending.clear()
        active.values.forEach { it.cancel() }; active.clear(); state(reason,false)
    }
    fun detach() { emit(JSONObject().put("v",1).put("type","detach").put("reason","user_closed")); disconnected("Detached") }
    fun receive(text: String) {
        if(text.toByteArray(Charsets.UTF_8).size>frameBytes) { close(1009,"frame limit"); disconnected("Oversize frame"); return }
        try { receive(JSONObject(text)) } catch(_: Exception) { emit(JSONObject().put("v",1).put("type","error").put("code","invalid_frame").put("message","Invalid frame").put("fatal",false)) }
    }
    private fun receive(frame: JSONObject) {
        require(frame.optInt("v")==1)
        when(frame.getString("type")) {
            "ping" -> emit(JSONObject().put("v",1).put("type","pong").put("id",frame.get("id")))
            "attached" -> {
                require(frame.getString("role")=="app" && frame.getInt("contract")==1)
                val limits=frame.getJSONObject("limits")
                frameBytes=limits.getInt("frame_bytes").coerceIn(1,1048576)
                inflight=limits.getInt("inflight").coerceIn(1,32)
                timeout=limits.getLong("request_timeout_ms").coerceIn(1,60000)
                ready=frame.getJSONObject("peer").getBoolean("present")
                state(if(ready) "Machine attached" else "App attached; waiting for machine",ready)
            }
            "bridge_detached" -> disconnected("Bridge detached: ${frame.optString("reason")}")
            "error" -> { if(frame.optBoolean("fatal")) disconnected("Bridge error: ${frame.optString("code")}") else state("Bridge error: ${frame.optString("code")}",ready) }
            "jrpc" -> handle(frame.getJSONObject("msg"))
            else -> error("Unknown frame")
        }
    }
    private fun handle(msg: JSONObject) {
        require(msg.optString("jsonrpc")=="2.0")
        if(!msg.has("method")) {
            pending.remove(msg.opt("id").toString())?.let { if(msg.has("error")) it.completeExceptionally(IllegalStateException(msg.getJSONObject("error").optString("message"))) else it.complete(msg.getJSONObject("result")) }; return
        }
        val method=msg.getString("method"); val params=msg.optJSONObject("params") ?: JSONObject()
        if(!msg.has("id")) { if(method=="notifications/mh.session.event") event(params); return }
        val id=msg.get("id"); val key=id.toString()
        fun failure(code: Int, message: String) { val error=JSONObject().put("code",code).put("message",message); if(code==-32001) error.put("data",JSONObject().put("method",method)); rpc(JSONObject().put("jsonrpc","2.0").put("id",id).put("error",error)) }
        synchronized(active) {
            if(active.size>=inflight || active.containsKey(key)) { failure(-32002,"bridge_busy"); return }
            val job=scope.launch(start=CoroutineStart.LAZY) {
                try {
                    val result=withTimeout(timeout) {
                        when(method) {
                            "initialize" -> JSONObject().put("protocolVersion","2025-06-18").put("serverInfo",JSONObject().put("name","mobile-harness").put("version","1.0.22")).put("capabilities",JSONObject().put("tools",JSONObject().put("listChanged",true)))
                            "ping" -> JSONObject()
                            "tools/list" -> JSONObject().put("tools",registry.tools())
                            "resources/list" -> JSONObject().put("resources",JSONArray())
                            "prompts/list" -> JSONObject().put("prompts",JSONArray())
                            "resources/read", "prompts/get" -> { failure(-32602,"Unknown resource or prompt"); return@withTimeout null }
                            "tools/call" -> {
                                val name=params.getString("name")
                                val tools=registry.tools()
                                if((0 until tools.length()).none { tools.getJSONObject(it).getString("name")==name }) { failure(-32601,"Unknown tool"); return@withTimeout null }
                                val token=params.optJSONObject("_meta")?.opt("progressToken")
                                fun progress(n: Int) { if(token!=null) notification("notifications/progress",JSONObject().put("progressToken",token).put("progress",n).put("total",100)) }
                                progress(0)
                                val ticker=launch { var n=0; while(isActive) { delay(1000); n=(n+1).coerceAtMost(99); progress(n) } }
                                val output=try { registry.invoke(name,params.optJSONObject("arguments") ?: JSONObject()) } finally { ticker.cancel() }
                                progress(100)
                                JSONObject().put("content",JSONArray().put(JSONObject().put("type","text").put("text",output.toString()))).put("isError",!output.optBoolean("ok")).put("structuredContent",output)
                            }
                            else -> { failure(-32601,"Method not found"); null }
                        }
                    }
                    if(result!=null) rpc(JSONObject().put("jsonrpc","2.0").put("id",id).put("result",result))
                } catch(_: TimeoutCancellationException) { failure(-32001,"bridge_timeout") }
                catch(e: CancellationException) { throw e }
                catch(_: Exception) { failure(-32602,"Invalid request or parameters") }
                finally { active.remove(key) }
            }
            active[key]=job; job.start()
        }
    }
}
