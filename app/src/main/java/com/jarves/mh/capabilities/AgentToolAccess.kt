package com.jarves.mh.capabilities

import android.content.Context
import com.jarves.mh.data.ApiKeyVault
import org.json.JSONObject

/** Tokens are passed to child environments only; configs and scripts never contain a credential. */
object AgentToolAccess {
    const val TOKEN = "capability-mcp:token"
    fun enabled(context: Context, agent: String) = context.getSharedPreferences("capability-tools",0).let { it.getBoolean("enabled",false) && it.getBoolean(agent,false) }
    fun environment(context: Context, agent: String): Map<String,String> = if(enabled(context,agent))
        ApiKeyVault(context).get(TOKEN)?.let { mapOf("MH_TOOLS_TOKEN" to it) } ?: emptyMap() else emptyMap()
    fun prepare(context: Context, agent: String, rootfs: java.io.File): java.io.File? {
        if(!enabled(context,agent)) return null
        if(agent=="claude") {
            val dir=java.io.File(rootfs,"tmp").apply { mkdirs() }
            dir.listFiles().orEmpty().filter { it.name.startsWith("mh-mcp-") && it.name.endsWith(".json") }.forEach { it.delete() }
            val file=java.io.File.createTempFile("mh-mcp-",".json",dir)
            file.writeText(JSONObject().put("mcpServers",JSONObject().put("mobile-harness",JSONObject()
                .put("type","http").put("url","http://127.0.0.1:8765/mcp")
                .put("headers",JSONObject().put("Authorization","Bearer \${MH_TOOLS_TOKEN}")))).toString())
            context.getSharedPreferences("capability-tools",0).edit().putString("status:$agent","Config written · ${java.util.Date()}").apply()
            return file
        }
        val script=java.io.File(rootfs,"usr/local/bin/mh")
        script.parentFile?.mkdirs()
        context.assets.open("tools/mh").use { input -> script.outputStream().use { input.copyTo(it) } }
        check(script.setExecutable(true,false)) { "Cannot install mh executable" }
        context.getSharedPreferences("capability-tools",0).edit().putString("status:$agent","mh installed; instructions injected · ${java.util.Date()}").apply()
        return null
    }
    fun claudeArgs(file: java.io.File?): List<String> = if(file==null) emptyList() else listOf("--mcp-config","/tmp/${file.name}")
    fun prompt(context: Context, agent: String): String {
        if(!enabled(context,agent)) return ""
        return """
            Mobile Harness app tools: http://127.0.0.1:8765/mcp (authenticated loopback).
            Use the installed shell command `mh tools` to discover tools before guessing names or parameters.
            Call with `mh call <name> '<json>'`, for example: mh call nex.notes.list '{}'.
            The command returns JSON and exits nonzero on failure. Its token comes from MH_TOOLS_TOKEN; never print or persist it. Writes have real effects: obey the user's scope. Code-project operations require an existing projectId.
        """.trimIndent()+"\n"
    }
}
