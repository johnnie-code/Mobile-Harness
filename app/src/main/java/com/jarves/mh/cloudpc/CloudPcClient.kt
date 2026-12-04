package com.jarves.mh.cloudpc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Base64
import com.jarves.mh.connections.Connection
import com.jarves.mh.connections.IntegrationClient
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** All Cloud PC wire shapes live here. HTTP uses the app integration transport; OkHttp supplies
 * the WebSocket support missing from HttpURLConnection. No machine credentials are accepted. */
interface CloudPcApi {
    fun events(since: String, active: () -> Boolean, receive: (String, JSONObject) -> Unit)
    fun sshKeys(method: String = "GET", body: JSONObject? = null, id: String = ""): JSONObject
    fun sshTunnel(session: String): PcSshTunnel
    fun status(): JSONObject
    fun control(action: String): JSONObject
    fun exec(body: JSONObject): JSONObject
    fun jobs(): JSONObject
    fun job(id: String, since: String = ""): JSONObject
    fun socket(kind: String, session: String, receive: (JSONObject) -> Unit, state: (String) -> Unit): PcSocket
}
interface PcSocket { fun send(frame: JSONObject): Boolean; fun close(); fun close(code: Int, reason: String) { close() } }
fun effectiveCloudPcUrl(endpoint: String): String = runCatching { java.net.URI(endpoint).let { require(it.scheme in setOf("http","https") && !it.rawAuthority.isNullOrBlank()); "${it.scheme}://${it.rawAuthority}" } }.getOrDefault(endpoint)
class PcHttpFailure(val status: Int, detail: String): java.io.IOException("HTTP $status · $detail")
fun pcConnectionLabel(error: Throwable?): String = when {
    error == null -> "Reachable"
    error is PcHttpFailure && error.status in setOf(401,403) -> "Unauthorized"
    error is PcHttpFailure -> "Reachable"
    else -> "Unreachable"
}
fun pcActionResult(action: String, result: JSONObject): String = "$action · HTTP ${result.optInt("_http_status",200)} · ${result.toString()}"
class CloudPcClient(private val endpoint: () -> String, private val token: () -> String?) : CloudPcApi {
    private val http = IntegrationClient { _: String -> token() }
    private fun connection(): Connection {
        return Connection(id="cloudpc",name="Cloud PC",kind="cloudpc",endpoint=effectiveCloudPcUrl(endpoint()))
    }
    private fun request(path: String, method: String = "GET", body: JSONObject? = null) =
        http.request(connection(), "/cloudpc/$path", method, body)
    override fun events(since: String, active: () -> Boolean, receive: (String, JSONObject) -> Unit) = http.events(connection(),"/cloudpc/events?since=${encode(since)}",active,receive)
    override fun sshKeys(method: String, body: JSONObject?, id: String): JSONObject {
        require(method in setOf("GET","POST","DELETE"))
        return request("ssh/keys"+if(id.isBlank()) "" else "/${encode(id)}",method,body)
    }
    override fun sshTunnel(session: String): PcSshTunnel {
        val c=connection(); IntegrationClient.validateEndpoint(c.endpoint)
        val url=c.endpoint.replaceFirst("https:","wss:").replaceFirst("http:","ws:")+"/cloudpc/ssh?session=${encode(session)}"
        return PcSshTunnel(sockets,Request.Builder().url(url).header("Authorization","Bearer ${token()}").build())
    }
    private fun controlRequest(path: String, method: String = "GET"): JSONObject {
        val c=connection()
        IntegrationClient.validateEndpoint(c.endpoint)
        val builder=Request.Builder().url(c.endpoint+"/cloudpc/"+path)
        token()?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization","Bearer $it") }
        if(method=="POST") builder.post("{}".toRequestBody("application/json".toMediaType()))
        sockets.newCall(builder.build()).execute().use { response ->
            val raw=response.body?.string().orEmpty().take(4096)
            val safe=token()?.takeIf { it.isNotBlank() }?.let { raw.replace(it,"[redacted]") } ?: raw
            val json=runCatching { JSONObject(safe) }.getOrElse { JSONObject().put("message",safe) }
            val message=json.optString("message").ifBlank { json.optString("detail").ifBlank { json.optString("error").ifBlank { safe.ifBlank { response.message } } } }
            if(!response.isSuccessful) throw PcHttpFailure(response.code,message)
            return json.put("_http_status",response.code)
        }
    }
    override fun status() = controlRequest("status")
    override fun control(action: String): JSONObject {
        require(action in setOf("start", "stop", "restart"))
        return controlRequest(action,"POST")
    }
    override fun exec(body: JSONObject) = request("agent/exec","POST",body)
    override fun jobs() = request("agent/jobs")
    override fun job(id: String, since: String) = request("agent/jobs/${encode(id)}?since=${encode(since)}")
    override fun socket(kind: String, session: String, receive: (JSONObject) -> Unit, state: (String) -> Unit): PcSocket {
        require(kind in setOf("desktop","terminal","mcp"))
        val c=connection(); IntegrationClient.validateEndpoint(c.endpoint)
        val url=c.endpoint.replaceFirst("https:","wss:").replaceFirst("http:","ws:")+"/cloudpc/$kind?session=${encode(session)}"
        val request=Request.Builder().url(url).header("Authorization","Bearer ${token()}").build()
        val ws=sockets.newWebSocket(request,object: WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { state("Connected") }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try { if(kind=="mcp" && text.toByteArray(Charsets.UTF_8).size>1048576) { webSocket.close(1009,"frame limit"); state("Disconnected: frame limit"); return }; require(text.length<=48*1024*1024); receive(JSONObject(token()?.takeIf { it.isNotBlank() }?.let { text.replace(it,"[redacted]") } ?: text)) }
                catch(e: Exception) { state("Invalid $kind frame: ${e.javaClass.simpleName}"); webSocket.close(1003,"Invalid frame") }
            }
            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) { if(kind=="mcp") { webSocket.close(1003,"Text frames required"); state("Disconnected: binary frame") } }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code,reason); state("Disconnected: $code ${reason.take(160)}") }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { state("Disconnected: $code ${reason.take(160)}") }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { state("Disconnected: ${response?.code ?: t.javaClass.simpleName}") }
        })
        return object: PcSocket {
            override fun send(frame: JSONObject)=ws.send(frame.toString())
            override fun close() { ws.close(1000,"detach viewer") }
            override fun close(code: Int, reason: String) { ws.close(code,reason) }
        }
    }
    companion object {
        private val sockets=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).pingInterval(20,TimeUnit.SECONDS).build()
        fun encode(s: String)=URLEncoder.encode(s,"UTF-8")
        fun pointer(x: Int,y: Int,buttons: Int)=JSONObject().put("type","pointer").put("x",x).put("y",y).put("buttons",buttons)
    }
}

/** Copy-on-update keeps Compose from drawing a mutable bitmap while the socket decodes. */
class PcFramebuffer {
    var bitmap: Bitmap? = null; private set
    @Synchronized fun apply(frame: JSONObject): Bitmap? {
        when(frame.getString("type")) {
            "connected", "resolution" -> {
                val w=frame.getInt("width"); val h=frame.getInt("height")
                require(w in 1..8192 && h in 1..8192 && w.toLong()*h<=16_777_216)
                bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            }
            "frame" -> {
                val previous=bitmap ?: throw IllegalArgumentException("connected/resolution required before framebuffer")
                val next=previous.copy(Bitmap.Config.ARGB_8888,true)
                val rects=frame.getJSONArray("rects"); require(rects.length()<=4096)
                for(i in 0 until rects.length()) {
                    val r=rects.getJSONObject(i); val x=r.getInt("x"); val y=r.getInt("y")
                    val w=r.getInt("width"); val h=r.getInt("height")
                    require(x>=0 && y>=0 && w>0 && h>0 && x.toLong()+w<=next.width && y.toLong()+h<=next.height)
                    val data=Base64.decode(r.getString("data"),Base64.DEFAULT)
                    when(r.optString("encoding","rgba")) {
                        "png", "jpeg" -> {
                            val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                            BitmapFactory.decodeByteArray(data,0,data.size,options)
                            require(options.outWidth==w && options.outHeight==h)
                            val tile=requireNotNull(BitmapFactory.decodeByteArray(data,0,data.size))
                            Canvas(next).drawBitmap(tile,x.toFloat(),y.toFloat(),null); tile.recycle()
                        }
                        "rgba", "raw" -> {
                            require(data.size.toLong()==w.toLong()*h*4)
                            val pixels=IntArray(w*h) { p -> val o=p*4
                                ((data[o+3].toInt() and 255) shl 24) or ((data[o].toInt() and 255) shl 16) or ((data[o+1].toInt() and 255) shl 8) or (data[o+2].toInt() and 255)
                            }
                            next.setPixels(pixels,0,w,x,y,w,h)
                        }
                        else -> error("Unsupported framebuffer encoding")
                    }
                }
                bitmap=next
            }
        }
        return if(frame.getString("type")=="frame") bitmap else null
    }
}
