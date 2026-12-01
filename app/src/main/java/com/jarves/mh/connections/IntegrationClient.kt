package com.jarves.mh.connections

import com.jarves.mh.data.ApiKeyVault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

class IntegrationFailure(message: String): Exception(message)

class IntegrationClient(private val secret: (String) -> String?) {
    constructor(vault: ApiKeyVault): this({ id -> vault.get(id) })
    fun request(c: Connection, path: String = "", method: String = "GET", body: JSONObject? = null, authenticated: Boolean = true, headers: Map<String,String> = emptyMap(), responseHeaders: ((HttpURLConnection) -> Unit)? = null): JSONObject {
        check(c.enabled) { "Connection disabled" }
        validateEndpoint(c.endpoint)
        val connection = URI(c.endpoint.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=12000; connection.readTimeout=60000; connection.requestMethod=method
            connection.setRequestProperty("Accept", if(c.kind=="mcp") "application/json, text/event-stream" else "application/json")
            headers.forEach { (key,value) -> connection.setRequestProperty(key,value) }
            connection.setRequestProperty("Content-Type", "application/json")
            (if(authenticated) secret(c.credentialId) else null)?.let { key ->
                if(c.kind=="anthropic") { connection.setRequestProperty("x-api-key",key); connection.setRequestProperty("anthropic-version","2023-06-01") }
                else connection.setRequestProperty("Authorization","Bearer $key")
            }
            if(body!=null) { connection.doOutput=true; connection.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code=connection.responseCode
            if(code !in 200..299) throw IntegrationFailure("HTTP $code. Check token scopes, endpoint, account quota and resource IDs. Response omitted to protect credentials.")
            responseHeaders?.invoke(connection)
            if(connection.contentType.orEmpty().startsWith("text/event-stream")) {
                connection.inputStream.limitBytes(2*1024*1024).bufferedReader().use { reader ->
                    val data=StringBuilder(); var total=0
                    while(true) {
                        val line=reader.readLine() ?: break; total+=line.length
                        if(total>2*1024*1024) throw IntegrationFailure("SSE response too large")
                        if(line.isEmpty() && data.isNotEmpty()) {
                            val key=secret(c.credentialId)
                            val raw=data.toString(); val event=JSONObject(if(key.isNullOrBlank()) raw else raw.replace(key,"[redacted]")); data.clear()
                            if(event.has("result") || event.has("error")) return event
                        } else if(line.startsWith("data:")) { if(data.isNotEmpty()) data.append('\n'); data.append(line.removePrefix("data:").trimStart()) }
                    }
                }
                throw IntegrationFailure("SSE stream ended before an RPC response")
            }
            val bytes=connection.inputStream.use { it.readBounded(2*1024*1024+1) }
            check(bytes.size<=2*1024*1024) { "Response too large" }
            val text=String(bytes,Charsets.UTF_8)
            val key=secret(c.credentialId)
            return if(bytes.isEmpty()) JSONObject() else (if(text.trimStart().startsWith("[")) JSONObject().put("data",org.json.JSONArray(if(key.isNullOrBlank()) text else text.replace(key,"[redacted]"))) else if(text.trimStart().startsWith("{")) JSONObject(if(key.isNullOrBlank()) text else text.replace(key,"[redacted]")) else JSONObject().put("text",if(key.isNullOrBlank()) text else text.replace(key,"[redacted]")))
        } finally { connection.disconnect() }
    }
    /** Long-lived SSE transport shared by native integrations; caller owns retry/cursor policy. */
    fun events(c: Connection, path: String, active: () -> Boolean, receive: (String, JSONObject) -> Unit) {
        check(c.enabled); validateEndpoint(c.endpoint)
        val connection=URI(c.endpoint.trimEnd('/')+path).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects=false; connection.connectTimeout=12000; connection.readTimeout=25000
            connection.setRequestProperty("Accept","text/event-stream")
            val key=secret(c.credentialId)
            check(!key.isNullOrBlank()) { "Session token required" }
            connection.setRequestProperty("Authorization","Bearer $key")
            check(connection.responseCode in 200..299) { "Event stream HTTP ${connection.responseCode}" }
            connection.inputStream.bufferedReader().use { reader ->
                var id=""; val data=StringBuilder()
                while(active()) {
                    val line=reader.readLine() ?: break
                    require(line.length<=65536 && data.length+line.length<=131072) { "SSE event too large" }
                    if(line.isEmpty() && data.isNotEmpty()) {
                        receive(id,JSONObject(data.toString().replace(key,"[redacted]"))); data.clear()
                    } else if(line.startsWith("id:")) id=line.substring(3).trim()
                    else if(line.startsWith("data:")) { if(data.isNotEmpty()) data.append('\n'); data.append(line.substring(5).trimStart()) }
                }
            }
        } finally { connection.disconnect() }
    }
    fun test(c: Connection): String {
        if(c.kind=="webhook") { request(c,"/hooks/${c.id}","POST",JSONObject().put("event","connection-test")); return "Webhook workflow executed; inspect delivery log" }
        if(c.kind in setOf("telegram","slack","discord","whatsapp")) return ChannelGateway.send(c,secret,"Mobile Harness connection test")
        if(c.kind=="device") { request(c,"/health"); return "Remote bridge health request succeeded; native adb/SSH require separate tests" }
        if(c.kind in setOf("vercel","render","supabase","cloud")) { request(c,CloudIntegration.projects(c.kind)); return "Authenticated project-list request succeeded" }
        if(c.kind in setOf("github","gitlab","bitbucket")) { request(c,GitIntegration.listPath(c.kind)); return "Authenticated repository list request succeeded" }
        if(c.kind in setOf("openai","anthropic","agent")) return ProviderGateway(this).test(c)
        if(c.kind=="mcp") return "Discovered tools: " + McpClient(this).tools(c).toString()
        request(c); return "HTTP request succeeded; application protocol not tested"
    }
    companion object {
        fun validateEndpoint(endpoint: String) {
            val u=URI(endpoint.trim())
            require(u.host!=null && u.userInfo==null && u.rawQuery==null && u.rawFragment==null)
            require(u.scheme=="https" || (u.scheme=="http" && u.host in setOf("127.0.0.1","localhost","[::1]")))
        }
    }
}
