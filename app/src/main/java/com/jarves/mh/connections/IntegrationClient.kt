package com.jarves.mh.connections

import com.jarves.mh.data.ApiKeyVault
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

class IntegrationClient(private val vault: ApiKeyVault) {
    fun request(c: Connection, path: String = "", method: String = "GET", body: JSONObject? = null, authenticated: Boolean = true): JSONObject {
        check(c.enabled) { "Connection disabled" }
        validateEndpoint(c.endpoint)
        val connection = URI(c.endpoint.trimEnd('/') + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=12000; connection.readTimeout=60000; connection.requestMethod=method
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json")
            (if(authenticated) vault.get(c.credentialId) else null)?.let { key ->
                if(c.kind=="anthropic") { connection.setRequestProperty("x-api-key",key); connection.setRequestProperty("anthropic-version","2023-06-01") }
                else connection.setRequestProperty("Authorization","Bearer $key")
            }
            if(body!=null) { connection.doOutput=true; connection.outputStream.use { it.write(body.toString().toByteArray()) } }
            val code=connection.responseCode
            check(code in 200..299) { "HTTP $code (response omitted to protect credentials)" }
            val bytes=connection.inputStream.use { it.readNBytes(2*1024*1024+1) }
            check(bytes.size<=2*1024*1024) { "Response too large" }
            val text=String(bytes,Charsets.UTF_8)
            val key=vault.get(c.credentialId)
            return if(bytes.isEmpty()) JSONObject() else (if(text.trimStart().startsWith("[")) JSONObject().put("data",org.json.JSONArray(if(key.isNullOrBlank()) text else text.replace(key,"[redacted]"))) else if(text.trimStart().startsWith("{")) JSONObject(if(key.isNullOrBlank()) text else text.replace(key,"[redacted]")) else JSONObject().put("text",if(key.isNullOrBlank()) text else text.replace(key,"[redacted]")))
        } finally { connection.disconnect() }
    }
    fun test(c: Connection): String {
        if(c.kind in setOf("telegram","slack","discord","whatsapp")) return ChannelGateway.send(c,vault,"Mobile Harness connection test")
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
