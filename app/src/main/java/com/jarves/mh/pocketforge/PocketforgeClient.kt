package com.jarves.mh.pocketforge

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal MCP (Model Context Protocol) client for the Pocketforge service.
 *
 * Pocketforge speaks JSON-RPC 2.0 over HTTP: one POST per call, answered either with
 * `application/json` or with a short `text/event-stream` frame. It also sleeps when idle and
 * answers 502/503 for the first request, so every call retries once after a short pause.
 *
 * No third-party HTTP dependency: this mirrors [com.jarves.mh.network.GitHubClient].
 */
class PocketforgeClient(
    private val endpointProvider: () -> String,
    private val tokenProvider: () -> String?,
) {

    data class ToolInfo(val name: String, val description: String, val schema: JSONObject?)

    class PocketforgeException(message: String, val httpStatus: Int? = null) : Exception(message)

    private var nextId = 1

    fun endpoint(): String = endpointProvider().trim().ifBlank { DEFAULT_ENDPOINT }

    fun hasToken(): Boolean = !tokenProvider().isNullOrBlank()

    /** Runs `tools/list`; returns the tool names the server exposes. */
    fun listTools(): List<ToolInfo> {
        val result = rpc("tools/list", JSONObject())
        val tools = result.optJSONArray("tools") ?: JSONArray()
        return (0 until tools.length()).map { index ->
            val item = tools.optJSONObject(index) ?: JSONObject()
            ToolInfo(
                name = item.optString("name"),
                description = item.optString("description"),
                schema = item.optJSONObject("inputSchema"),
            )
        }.filter { it.name.isNotBlank() }
    }

    /** Calls one tool and returns its decoded JSON payload (text content is parsed when possible). */
    fun call(name: String, arguments: JSONObject = JSONObject()): JSONObject {
        val result = rpc(
            "tools/call",
            JSONObject().put("name", name).put("arguments", arguments),
        )
        if (result.optBoolean("isError")) {
            throw PocketforgeException(result.readTextContent().ifBlank { "$name failed" })
        }
        return result
    }

    // --- Pocketforge tool surface -----------------------------------------------------------------

    fun listSessions(): JSONObject = call("forge_session_list")

    fun openSession(repo: String, baseRef: String? = null, branch: String? = null): JSONObject =
        call(
            "forge_session_open",
            JSONObject().put("repo", repo).apply {
                baseRef?.takeIf(String::isNotBlank)?.let { put("baseRef", it) }
                branch?.takeIf(String::isNotBlank)?.let { put("branch", it) }
            },
        )

    fun shell(sessionId: String, command: String, timeoutMs: Int = 20_000): JSONObject =
        call(
            "forge_shell",
            JSONObject()
                .put("sessionId", sessionId)
                .put("command", command)
                .put("timeoutMs", timeoutMs),
        )

    fun listFiles(sessionId: String, dirPath: String? = null): JSONObject = call(
        "forge_files_list",
        JSONObject().put("sessionId", sessionId).apply {
            dirPath?.takeIf(String::isNotBlank)?.let { put("dirPath", it) }
        },
    )

    fun readFile(sessionId: String, path: String): JSONObject =
        call("forge_files_read", JSONObject().put("sessionId", sessionId).put("path", path))

    fun writeFile(sessionId: String, path: String, content: String, message: String? = null): JSONObject =
        call(
            "forge_files_write",
            JSONObject()
                .put("sessionId", sessionId)
                .put("path", path)
                .put("content", content)
                .apply { message?.takeIf(String::isNotBlank)?.let { put("message", it) } },
        )

    fun openPullRequest(sessionId: String, title: String, body: String? = null): JSONObject =
        call(
            "forge_pr_open",
            JSONObject().put("sessionId", sessionId).put("title", title).apply {
                body?.takeIf(String::isNotBlank)?.let { put("body", it) }
            },
        )

    /** Worker mutations are never automatically retried. Routes use the MCP endpoint's origin. */
    fun workerPost(route: String, payload: JSONObject): JSONObject {
        require(route.matches(Regex("/api/workers/[A-Za-z0-9/_-]+")))
        val source = URL(endpoint())
        val url = URL(source.protocol, source.host, source.port, route)
        return post(payload.toString(), url, worker = true)
    }

    // --- transport ---------------------------------------------------------------------------------

    private fun rpc(method: String, params: JSONObject): JSONObject {
        val payload = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", nextId++)
            .put("method", method)
            .put("params", params)
        val body = payload.toString()
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                return post(body)
            } catch (error: PocketforgeException) {
                lastError = error
                val transient = error.httpStatus == 502 || error.httpStatus == 503 || error.httpStatus == 504
                if (!transient || attempt == 1) throw error
                Thread.sleep(if (attempt == 0) 2_000 else 4_000)
            }
        }
        throw lastError ?: PocketforgeException("Pocketforge request failed")
    }

    private fun post(body: String, url: URL = URL(endpoint()), worker: Boolean = false): JSONObject {
        val token = tokenProvider()?.trim()
        if (token.isNullOrBlank()) throw PocketforgeException("No Pocketforge token saved")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = "POST"
            connectTimeout = if (worker) 10_000 else 20_000
            readTimeout = if (worker) 10_000 else 60_000
            doOutput = true
            setRequestProperty("content-type", "application/json")
            setRequestProperty("accept", "application/json, text/event-stream")
            setRequestProperty("authorization", "Bearer $token")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                }.orEmpty()
                throw PocketforgeException(
                    "Pocketforge returned HTTP $status${if (message.isBlank()) "" else ": ${message.take(300)}"}",
                    status,
                )
            }
            val raw = connection.inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            }
            return if (worker) JSONObject(raw) else parseResponse(raw)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://pocketforge-x51d.onrender.com/mcp"

        /**
         * Accepts plain JSON, or an SSE frame (`event: message` / `data: {...}` lines).
         * Pure function so it can be unit tested without a device.
         */
        fun parseResponse(raw: String): JSONObject {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) throw PocketforgeException("Empty response from Pocketforge")
            val json = if (trimmed.startsWith("{")) {
                trimmed
            } else {
                trimmed.lineSequence()
                    .filter { it.startsWith("data:") }
                    .map { it.removePrefix("data:").trim() }
                    .lastOrNull { it.startsWith("{") }
                    ?: throw PocketforgeException("Unexpected Pocketforge response: ${trimmed.take(200)}")
            }
            val envelope = runCatching { JSONObject(json) }
                .getOrElse { throw PocketforgeException("Invalid JSON from Pocketforge: ${json.take(200)}") }
            val error = envelope.optJSONObject("error")
            if (error != null) {
                throw PocketforgeException(error.optString("message").ifBlank { "Pocketforge error" })
            }
            return envelope.optJSONObject("result") ?: envelope
        }

        /** MCP tool results wrap their payload in `content: [{type: text, text}]`; parse the first JSON one. */
        fun JSONObject.readTextContent(): String {
            val content = optJSONArray("content") ?: return this.toString()
            for (index in 0 until content.length()) {
                val item = content.optJSONObject(index) ?: continue
                val text = item.optString("text")
                if (text.isNotBlank()) return text
            }
            return this.toString()
        }
    }
}

/** Same as [PocketforgeClient.readTextContent] but usable from callers that only hold the result. */
fun JSONObject.pocketforgeText(): String {
    val content = optJSONArray("content") ?: return toString()
    for (index in 0 until content.length()) {
        val item = content.optJSONObject(index) ?: continue
        val text = item.optString("text")
        if (text.isNotBlank()) return text
    }
    return toString()
}
