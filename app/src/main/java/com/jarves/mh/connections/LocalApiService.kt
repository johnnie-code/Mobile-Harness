package com.jarves.mh.connections

import android.app.*
import android.content.Intent
import android.os.IBinder
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.net.*
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

object ApiAuth {
    fun accepts(header: String?, secret: String?): Boolean = !secret.isNullOrBlank() && header!=null &&
        MessageDigest.isEqual(header.toByteArray(), "Bearer $secret".toByteArray())
}
/** Explicit user-started loopback API, bounded requests and one generation at a time. */
class LocalApiService: Service() {
    private var socket: ServerSocket?=null
    @Volatile private var activeClient: Socket?=null
    private val executor=Executors.newSingleThreadExecutor()
    override fun onBind(intent: Intent?): IBinder?=null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if(socket!=null) return START_NOT_STICKY
        try {
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("local-api","Local API",NotificationManager.IMPORTANCE_LOW))
            startForeground(906,Notification.Builder(this,"local-api").setContentTitle("kage local API")
                .setContentText("Listening on loopback port 8765; stop in Connections")
                .setSmallIcon(android.R.drawable.stat_notify_sync).build())
            val server=ServerSocket().apply { reuseAddress=true; bind(InetSocketAddress("127.0.0.1",8765),4) }
            socket=server; state.value="Listening at http://127.0.0.1:8765/v1"
            Thread({
                while(!server.isClosed) {
                    try { val client=server.accept(); client.soTimeout=15000
                        // No unbounded queued clients while a provider is slow.
                        if(active.compareAndSet(false,true)) executor.execute { try { activeClient=client; handle(client) } finally { activeClient=null; active.set(false) } }
                        else client.use { respond(it,503,JSONObject().put("error","Busy; retry later")) }
                    } catch(e: Exception) { if(!server.isClosed) state.value="Listener error; stop and restart" }
                }
            },"local-provider-api").start()
        } catch(e: Exception) { state.value="Could not start API (${e.javaClass.simpleName}); check port and notification permission"; stopSelf() }
        return START_NOT_STICKY
    }
    private fun handle(client: Socket) = client.use { s ->
        try {
            val input=s.getInputStream()
            fun line(): String { val out=StringBuilder(); while(true) { val b=input.read(); check(b>=0); if(b==10) return out.toString().trimEnd('\r'); check(out.length<8192); out.append(b.toChar()) } }
            val request=line().split(' '); require(request.size==3)
            val headers=mutableMapOf<String,String>(); var total=0
            while(true) { val l=line(); total+=l.length; require(total<16384); if(l.isEmpty()) break
                val split=l.indexOf(':'); require(split>0); val name=l.substring(0,split).lowercase(); require(!headers.containsKey(name)); headers[name]=l.substring(split+1).trim()
            }
            val vault=ApiKeyVault(this)
            val agentKeys=com.jarves.mh.capabilities.AgentApiKeys.of(this)
            // Read-only surfaces for an outside agent: what it may call, and which keys exist.
            if(request[1]=="/v1/ledger" || request[1]=="/v1/keys") {
                require(request[0]=="GET")
                val check=agentKeys.verify(headers["authorization"])
                if(check.outcome!=com.jarves.mh.capabilities.AuthOutcome.OK) {
                    respond(s,check.outcome.status,JSONObject().put("error",check.outcome.code).put("message",check.outcome.message)); return@use
                }
                if(request[1]=="/v1/ledger") {
                    respond(s,200,com.jarves.mh.capabilities.EndpointLedger.build(
                        com.jarves.mh.capabilities.AppCapabilities.get(application),agentKeys.list())); return@use
                }
                val keys=org.json.JSONArray()
                agentKeys.list().forEach { keys.put(JSONObject().put("id",it.id).put("label",it.label).put("prefix",it.prefix)
                    .put("createdAt",it.createdAt).put("lastUsedAt",it.lastUsedAt ?: JSONObject.NULL).put("revoked",it.revoked)) }
                respond(s,200,JSONObject().put("keys",keys).put("caller",check.label ?: "agent key")); return@use
            }
            if(request[1]=="/mcp") {
                if(!getSharedPreferences("capability-tools",0).getBoolean("enabled",false) && !com.jarves.mh.plugins.McpPluginStore(this).anyEnabled()) { respond(s,404,JSONObject().put("error","Tools disabled")); return@use }
                val toolToken=com.jarves.mh.capabilities.AgentToolAccess.authorizedToken(this,headers["authorization"],vault.get(com.jarves.mh.capabilities.AgentToolAccess.TOKEN))
                if(toolToken==null) {
                    // An app-issued agent key is the other way in; its refusals say which way it failed.
                    val issued=agentKeys.verify(headers["authorization"])
                    if(issued.outcome!=com.jarves.mh.capabilities.AuthOutcome.OK) {
                        respond(s,issued.outcome.status,JSONObject().put("error",issued.outcome.code).put("message",issued.outcome.message)); return@use
                    }
                    val presented=headers["authorization"].orEmpty().substringAfter(' ').trim()
                    require(headers["transfer-encoding"]==null)
                    val count=headers["content-length"]?.toIntOrNull() ?: 0; require(count in 1..131072)
                    val body=String(input.readBounded(count),Charsets.UTF_8)
                    val endpoint=com.jarves.mh.capabilities.McpEndpoint(com.jarves.mh.capabilities.AppCapabilities.get(application)) { presented }
                    endpoint.caller=issued.label
                    val output=kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { endpoint.handle(headers["authorization"],body) }
                    if(JSONObject(body).optString("method")=="notifications/initialized") {
                        s.getOutputStream().write("HTTP/1.1 202 Accepted\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    } else respond(s,output.first,output.second)
                    return@use
                }
                require(request[0]=="POST" && headers["transfer-encoding"]==null)
                val count=headers["content-length"]?.toIntOrNull() ?: 0; require(count in 1..131072)
                val bytes=input.readBounded(count); require(bytes.size==count)
                val endpoint=com.jarves.mh.capabilities.McpEndpoint(com.jarves.mh.capabilities.AppCapabilities.get(application)) { toolToken }
                val agent=com.jarves.mh.capabilities.AgentToolAccess.caller(this,headers["authorization"],vault.get(com.jarves.mh.capabilities.AgentToolAccess.TOKEN))
                endpoint.caller=agent
                endpoint.callerSession=com.jarves.mh.capabilities.AgentToolSessions.resolve(headers["authorization"],vault.get(com.jarves.mh.capabilities.AgentToolAccess.TOKEN).orEmpty())?.id
                if(agent!=null) endpoint.authorize={name -> name.startsWith("plugins.") || com.jarves.mh.capabilities.AgentToolAccess.enabled(this,agent)}
                val output=kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { endpoint.handle(headers["authorization"],String(bytes,Charsets.UTF_8)) }
                if(JSONObject(String(bytes,Charsets.UTF_8)).optString("method")=="notifications/initialized") {
                    s.getOutputStream().write("HTTP/1.1 202 Accepted\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                } else respond(s,output.first,output.second)
                return@use
            }

            val store=ConnectionStore(File(filesDir,"connections.json"))
            val hook=WebhookRouter.match(request[1],store.list())
            if(hook!=null && request[0]=="POST") {
                if(!ApiAuth.accepts(headers["authorization"],vault.get(hook.credentialId))) { respond(s,401,JSONObject().put("error","Unauthorized")); return@use }
                require(headers["transfer-encoding"]==null)
                val count=headers["content-length"]?.toIntOrNull() ?: 0; require(count in 1..16000)
                val data=input.readBounded(count); require(data.size==count)
                WebhookRouter.execute(hook,String(data,Charsets.UTF_8),WorkspaceRecords.at(filesDir),RoutedGateway(store,ProviderGateway(IntegrationClient(vault))))
                respond(s,200,JSONObject().put("status","succeeded")); return@use
            }
            if(!ApiAuth.accepts(headers["authorization"],vault.get("local-api:token"))) { respond(s,401,JSONObject().put("error","Unauthorized")); return@use }
            if(request[0]=="POST" && request[1]=="/v1/browser") {
                require(headers["transfer-encoding"]==null)
                val count=headers["content-length"]?.toIntOrNull() ?: 0; require(count in 1..16000)
                val bytes=input.readBounded(count); require(bytes.size==count)
                val output=BrowserController.execute(JSONObject(String(bytes,Charsets.UTF_8)))
                respond(s,200,JSONObject().put("result",output)); return@use
            }
            if(request[0]=="GET" && request[1]=="/v1/models") {
                respond(s,200,JSONObject().put("object","list").put("data",JSONArray().put(JSONObject().put("id","phone-router").put("object","model")))); return@use
            }
            if(request[0]!="POST" || request[1]!="/v1/chat/completions") { respond(s,404,JSONObject().put("error","Route not found")); return@use }
            require(headers["transfer-encoding"]==null)
            val length=headers["content-length"]?.toIntOrNull() ?: error("Length required"); require(length in 1..65536)
            val bytes=input.readBounded(length); require(bytes.size==length)
            val body=JSONObject(String(bytes,Charsets.UTF_8)); require(!body.optBoolean("stream")) { "Streaming unsupported" }
            require(body.optString("model","phone-router")=="phone-router")
            val messages=body.getJSONArray("messages"); require(messages.length() in 1..100)
            val prompt=(0 until messages.length()).joinToString("\n") { i -> val m=messages.getJSONObject(i); "${m.getString("role")}: ${m.getString("content")}" }
            val result=RoutedGateway(ConnectionStore(File(filesDir,"connections.json")),ProviderGateway(IntegrationClient(vault))).complete(prompt,RoutingPreference(getSharedPreferences("model-routing",0).getString("goal","balanced") ?: "balanced"))
            respond(s,200,JSONObject().put("id","chatcmpl-${java.util.UUID.randomUUID()}").put("object","chat.completion")
                .put("created",System.currentTimeMillis()/1000).put("model","phone-router").put("routing_explanation",result.second)
                .put("choices",JSONArray().put(JSONObject().put("index",0).put("finish_reason","stop").put("message",JSONObject().put("role","assistant").put("content",result.first)))))
        } catch(e: Exception) { runCatching { respond(s,400,JSONObject().put("error","Request failed (${e.javaClass.simpleName}). Only non-streaming text messages and model phone-router are supported; check configured providers.")) } }
    }
    private fun respond(s: Socket,code: Int,body: JSONObject) {
        val bytes=body.toString().toByteArray(Charsets.UTF_8)
        s.getOutputStream().write("HTTP/1.1 $code Response\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()+bytes)
    }
    override fun onDestroy() { runCatching { activeClient?.close() }; runCatching { socket?.close() }; executor.shutdownNow(); if(socket!=null) state.value="Stopped"; super.onDestroy() }
    companion object { val state=MutableStateFlow("Stopped"); private val active=java.util.concurrent.atomic.AtomicBoolean() }
}
