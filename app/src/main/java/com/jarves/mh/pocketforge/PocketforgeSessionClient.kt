package com.jarves.mh.pocketforge

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** App-facing sessions only. No cloud checkout or MCP session fallback. */
internal class PocketforgeSessionClient(private val endpoint: String, private val token: String?) {
    fun create(workerId: String, projectId: String) = request("/api/native-sessions", "POST", JSONObject().put("workerId", workerId).put("projectId", projectId))
    fun turn(id: String, prompt: String, requestId: String) = request("${route(id)}/turns", "POST", JSONObject().put("prompt", prompt).put("requestId", requestId))
    fun poll(id: String, after: Int) = request("${route(id)}?after=$after", "GET")
    fun cancel(id: String) = request("${route(id)}/cancel", "POST", JSONObject())
    private fun route(id: String): String {
        if (!Regex("[A-Za-z0-9_-]{1,200}").matches(id)) throw WorkerFailure("INVALID_INPUT", "Invalid native session ID")
        return "/api/native-sessions/$id"
    }
    private fun request(path: String, method: String, body: JSONObject? = null): JSONObject {
        if (token.isNullOrBlank()) throw WorkerFailure("RUNTIME_UNAVAILABLE", "Save an admin/unscoped PocketForge token first")
        val origin = URL(endpoint)
        val connection = URL(origin.protocol, origin.host, origin.port, path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000; connection.readTimeout = 15000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = when (status) {
                    404, 405 -> "PocketForge server does not support native sessions yet. Update the server; no cloud fallback was used."
                    401 -> "PocketForge token rejected (401). Save a valid admin token."
                    403 -> "PocketForge native sessions require an admin/unscoped token and a connected projects-capable phone worker (403)."
                    else -> "PocketForge native session request failed (HTTP $status)"
                }
                throw PocketforgeClient.PocketforgeException(message, status)
            }
            val raw = connection.inputStream.bufferedReader().use { reader ->
                val buffer = StringBuilder()
                val chunk = CharArray(8192)
                while (true) {
                    val count = reader.read(chunk)
                    if (count < 0) break
                    buffer.append(chunk, 0, count)
                    if (buffer.length > 2200000) throw WorkerFailure("EXECUTION_FAILED", "Native session response exceeds the client page limit")
                }
                buffer.toString()
            }
            return JSONObject(raw)
        } finally { connection.disconnect() }
    }
}
