package com.jarves.mh.runtime

import com.jarves.mh.model.RiskLevel
import com.jarves.mh.model.RuntimeEvent
import com.jarves.mh.model.ToolRequest
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** MiMo Code's public local-server API. Never uses the CLI's permission-bypass flags. */
internal class MimoApi(baseUrl: String, password: String) : MimoTurnTransport {
    private val base = baseUrl.toHttpUrl().also {
        require(it.scheme == "http" && it.host == "127.0.0.1" && it.username.isEmpty() && it.password.isEmpty()) {
            "MiMo server must use IPv4 loopback"
        }
        require(it.encodedPath == "/" && it.query == null && it.fragment == null)
    }
    private val authorization = Credentials.basic("mimocode", password.also { require(it.isNotBlank()) })
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val calls = java.util.concurrent.ConcurrentHashMap.newKeySet<Call>()

    fun health(): JSONObject = json("GET", listOf("global", "health"))
    fun providers(): JSONObject = json("GET", listOf("provider"))
    fun createSession(): String = json("POST", listOf("session"), JSONObject()).getString("id")
    fun session(id: String): JSONObject = json("GET", listOf("session", id))
    override fun prompt(session: String, text: String, model: MimoModel) {
        json("POST", listOf("session", session, "prompt_async"), JSONObject()
            .put("model", JSONObject().put("providerID", model.provider).put("modelID", model.id))
            .put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", text))))
    }
    fun permission(id: String, approved: Boolean) {
        json("POST", listOf("permission", id, "reply"), JSONObject().put("reply", if (approved) "once" else "reject"))
    }
    fun abort(session: String) { json("POST", listOf("session", session, "abort"), JSONObject()) }
    override fun cancel() { calls.forEach { it.cancel() } }

    /** Returns when the consumer has seen a terminal state; disconnects are errors, never success. */
    override fun events(consume: (JSONObject) -> Boolean) {
        val call = client.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()
            .newCall(request("GET", listOf("event"), null).header("Accept", "text/event-stream").build())
        calls.add(call)
        try {
            call.execute().use { response ->
                check(response.isSuccessful && response.header("Content-Type").orEmpty().startsWith("text/event-stream")) {
                    "MiMo event stream failed (HTTP ${response.code})"
                }
                val source = checkNotNull(response.body).source()
                val data = StringBuilder()
                while (!source.exhausted()) {
                    val line = source.readUtf8LineStrict(MAX_EVENT_BYTES.toLong())
                    if (line.isEmpty()) {
                        if (data.isNotEmpty()) {
                            if (!consume(JSONObject(data.toString()))) return
                            data.setLength(0)
                        }
                    } else if (line.startsWith("data:")) {
                        val value = line.removePrefix("data:").removePrefix(" ")
                        require(data.length + value.length + 1 <= MAX_EVENT_BYTES) { "MiMo event exceeds limit" }
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(value)
                    }
                }
                error("MiMo event stream disconnected")
            }
        } finally { calls.remove(call) }
    }
    private fun request(method: String, segments: List<String>, body: JSONObject?): Request.Builder {
        val url = base.newBuilder().apply { segments.forEach { require(it.isNotEmpty()); addPathSegment(it) } }.build()
        return Request.Builder().url(url).header("Authorization", authorization)
            .method(method, body?.toString()?.toRequestBody("application/json".toMediaType()))
    }
    private fun json(method: String, segments: List<String>, body: JSONObject? = null): JSONObject {
        val call = client.newCall(request(method, segments, body).build())
        calls.add(call)
        try {
            return call.execute().use { response ->
                check(response.isSuccessful) { "MiMo API failed (HTTP ${response.code})" }
                val source = response.body?.source() ?: return@use JSONObject()
                require(!source.request(MAX_EVENT_BYTES.toLong() + 1)) { "MiMo API response exceeds limit" }
                val raw = source.readUtf8().trim()
                if (raw.startsWith("{")) JSONObject(raw) else {
                    require(raw.isEmpty() || raw == "true") { "Unexpected MiMo API response" }
                    JSONObject()
                }
            }
        } finally { calls.remove(call) }
    }
    companion object { const val MAX_EVENT_BYTES = 2_097_152 }
}

internal data class MimoModel(val provider: String, val id: String, val name: String) {
    val key get() = "$provider/$id"
    companion object {
        /** The server, rather than guessed vendor/model names, supplies available connected models. */
        fun connected(response: JSONObject): List<MimoModel> {
            val connected = response.optJSONArray("connected") ?: JSONArray()
            val ids = (0 until connected.length()).map { connected.getString(it) }.toSet()
            val all = response.optJSONArray("all") ?: JSONArray()
            return buildList {
                for (i in 0 until all.length()) {
                    val provider = all.getJSONObject(i)
                    val id = provider.getString("id")
                    if (id !in ids) continue
                    val models = provider.optJSONObject("models") ?: continue
                    models.keys().forEach { model ->
                        add(MimoModel(id, model, models.getJSONObject(model).optString("name", model)))
                    }
                }
            }.sortedBy { it.key }
        }
    }
}

/** Maps documented MiMo bus events, retaining part IDs so snapshots replace rather than duplicate text. */
internal class MimoEventDecoder(private val remoteSession: String, private val localSession: String) {
    private val assistants = mutableSetOf<String>()
    private val tools = mutableMapOf<String, String>()
    private val textParts = mutableMapOf<String, String>()
    private var busy = false
    var idle = false; private set
    var failure: String? = null; private set

    fun decode(event: JSONObject): List<RuntimeEvent> {
        val p = event.optJSONObject("properties") ?: return emptyList()
        val type = event.optString("type")
        if (type == "message.updated") {
            val info = p.optJSONObject("info") ?: return emptyList()
            if (info.optString("sessionID") == remoteSession && info.optString("role") == "assistant") {
                assistants.add(info.getString("id"))
            }
            return emptyList()
        }
        if (type == "message.part.delta") {
            if (p.optString("sessionID") != remoteSession || p.optString("messageID") !in assistants || p.optString("field") != "text") return emptyList()
            val id = p.getString("partID")
            val text = textParts[id].orEmpty() + p.getString("delta")
            require(text.length <= MimoApi.MAX_EVENT_BYTES) { "MiMo text part exceeds limit" }
            textParts[id] = text
            return listOf(RuntimeEvent.AssistantSnapshot(localSession, id, text))
        }
        if (type == "message.part.updated") {
            val part = p.optJSONObject("part") ?: return emptyList()
            if (part.optString("sessionID") != remoteSession || part.optString("messageID") !in assistants) return emptyList()
            return when (part.optString("type")) {
                "text" -> {
                    val id = part.getString("id")
                    val text = part.optString("text")
                    if (textParts.put(id, text) == text) emptyList()
                    else listOf(RuntimeEvent.AssistantSnapshot(localSession, id, text))
                }
                "tool" -> {
                    val state = part.optJSONObject("state") ?: return emptyList()
                    val id = part.getString("id")
                    val status = state.optString("status")
                    if (tools.put(id, status) == status) return emptyList()
                    val name = part.getString("tool")
                    when (status) {
                        "running" -> listOf(RuntimeEvent.ToolStarted(localSession, name, state.optJSONObject("input")?.toString().orEmpty()))
                        "completed", "error" -> listOf(RuntimeEvent.ToolCompleted(localSession, name,
                            if (status == "error") state.optString("error") else state.optString("output")))
                        else -> emptyList()
                    }
                }
                else -> emptyList()
            }
        }
        if (p.optString("sessionID") != remoteSession) return emptyList()
        when (type) {
            "question.asked" -> failure = "MiMo Code needs a question answered. Question forms are not supported yet; describe your decision in Chat and retry."
            "permission.asked" -> return listOf(RuntimeEvent.ToolRequested(localSession, ToolRequest(
                approvalId = p.getString("id"), sessionId = localSession, toolName = p.getString("permission"),
                explanation = "MiMo Code requests permission for ${p.optJSONArray("patterns") ?: JSONArray()}",
                risk = RiskLevel.HIGH, sessionGrantExplanation="Allow for this run approves repeated requests with the same MiMo permission patterns and metadata. Patterns may cover different tool arguments. Grants expire when the run ends.", sessionGrantKey=permissionInputKey(p.getString("permission"),JSONObject().put("patterns",p.optJSONArray("patterns") ?: JSONArray()).put("metadata",p.optJSONObject("metadata") ?: JSONObject())))))
            "session.status" -> when (p.optJSONObject("status")?.optString("type")) {
                "busy", "retry" -> busy = true
                "idle" -> if (busy) idle = true
            }
            "session.error" -> failure = p.optJSONObject("error")?.let {
                it.optJSONObject("data")?.optString("message")?.takeIf(String::isNotBlank) ?: it.optString("name", "MiMo session failed")
            } ?: "MiMo session failed"
        }
        return emptyList()
    }
}
