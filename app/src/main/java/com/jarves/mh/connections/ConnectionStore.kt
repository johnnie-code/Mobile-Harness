package com.jarves.mh.connections

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Non-secret integration metadata. Credentials live exclusively in ApiKeyVault. */
data class Connection(
    val id: String = UUID.randomUUID().toString(),
    val name: String, val kind: String, val endpoint: String,
    val model: String = "", val scopes: String = "", val enabled: Boolean = true,
    val status: String = "Not tested", val priority: Int = 50,
) {
    val credentialId get() = "connection:$id"
    fun json() = JSONObject().put("id", id).put("name", name).put("kind", kind)
        .put("endpoint", endpoint).put("model", model).put("scopes", scopes)
        .put("enabled", enabled).put("status", status).put("priority", priority)
    companion object {
        fun parse(j: JSONObject) = Connection(j.getString("id"), j.getString("name"), j.getString("kind"),
            j.getString("endpoint"), j.optString("model"), j.optString("scopes"), j.optBoolean("enabled", true),
            j.optString("status", "Not tested"), j.optInt("priority", 50))
    }
}

class ConnectionStore(private val file: File) {
    @Synchronized fun list(): List<Connection> {
        if (!file.exists()) return emptyList()
        val a = JSONArray(file.readText())
        return (0 until a.length()).map { Connection.parse(a.getJSONObject(it)) }
    }
    @Synchronized fun save(c: Connection) = write(list().filterNot { it.id == c.id } + c)
    @Synchronized fun remove(id: String) = write(list().filterNot { it.id == id })
    private fun write(rows: List<Connection>) {
        file.parentFile?.mkdirs()
        val temp = File(file.path + ".tmp")
        temp.outputStream().use { out -> out.write(JSONArray(rows.map { it.json() }).toString().toByteArray()); out.fd.sync() }
        check(temp.renameTo(file)) { "Could not persist connections" }
    }
}

object ConnectionCatalog {
    val templates = listOf(
        Connection(name="OpenAI", kind="openai", endpoint="https://api.openai.com/v1", model="gpt-4.1-mini"),
        Connection(name="Anthropic", kind="anthropic", endpoint="https://api.anthropic.com/v1", model="claude-sonnet-4-5"),
        Connection(name="Gemini", kind="openai", endpoint="https://generativelanguage.googleapis.com/v1beta/openai", model="gemini-2.5-flash"),
        Connection(name="OpenRouter", kind="openai", endpoint="https://openrouter.ai/api/v1", model="openai/gpt-4.1-mini"),
        Connection(name="Custom provider", kind="openai", endpoint="https://example.com/v1"),
        Connection(name="Telegram",kind="telegram",endpoint="https://api.telegram.org",scopes="Bot token; model/resource field = destination chat ID"),
        Connection(name="Discord",kind="discord",endpoint="https://discord.com",scopes="Incoming webhook URL stored as credential; posting only"),
        Connection(name="Slack",kind="slack",endpoint="https://hooks.slack.com",scopes="Incoming webhook URL stored as credential; posting only"),
        Connection(name="WhatsApp",kind="whatsapp",endpoint="https://graph.facebook.com/v22.0",scopes="whatsapp_business_messaging; model/resource = phone-number-id:recipient"),
        Connection(name="Device / remote bridge",kind="device",endpoint="https://example.com/bridge",scopes="Bridge token; explicit commands/file operations only"),
        Connection(name="Vercel",kind="vercel",endpoint="https://api.vercel.com",scopes="Selected team/projects token"),
        Connection(name="Render",kind="render",endpoint="https://api.render.com/v1",scopes="Account API token; restrict account role"),
        Connection(name="Supabase",kind="supabase",endpoint="https://api.supabase.com/v1",scopes="Management API access token"),
        Connection(name="Custom cloud REST",kind="cloud",endpoint="https://example.com/api",scopes="Configure vendor-specific scoped token"),
        Connection(name="GitHub",kind="github",endpoint="https://api.github.com",scopes="Fine-grained repositories: contents and pull requests; grant write only when needed"),
        Connection(name="GitLab",kind="gitlab",endpoint="https://gitlab.com/api/v4",scopes="read_api; api for writes"),
        Connection(name="Bitbucket",kind="bitbucket",endpoint="https://api.bitbucket.org/2.0",scopes="repository and pullrequest; bearer access token"),
        Connection(name="Inbound webhook", kind="webhook", endpoint="http://127.0.0.1:8765", model="Summarize the incoming event"),
        Connection(name="Compatible agent", kind="agent", endpoint="https://example.com/v1", model="agent"),
        Connection(name="MCP HTTP", kind="mcp", endpoint="https://example.com/mcp"),
    )
}
