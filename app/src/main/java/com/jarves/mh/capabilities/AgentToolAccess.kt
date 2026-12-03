package com.jarves.mh.capabilities

import android.content.Context
import com.jarves.mh.data.ApiKeyVault
import org.json.JSONObject

/** Tokens are passed to child environments only; configs and scripts never contain a credential. */
object AgentToolAccess {
    const val TOKEN = "capability-mcp:token"
    fun enabled(context: Context, agent: String) = context.getSharedPreferences("capability-tools",0).let { it.getBoolean("enabled",false) && it.getBoolean(agent,false) }
    fun transportEnabled(context: Context,agent: String)=enabled(context,agent) || com.jarves.mh.plugins.McpPluginStore(context).anyEnabled(agent)
    fun caller(context: Context,header: String?,secret: String?): String? {
        if(secret.isNullOrBlank()) return null
        AgentToolSessions.resolve(header,secret)?.takeIf {transportEnabled(context,it.agent)}?.let {return it.agent}
        return harnesses.firstOrNull {transportEnabled(context,it) && com.jarves.mh.connections.ApiAuth.accepts(header,scopedToken(secret,it))}
    }
    internal fun openSession(context: Context,agent: String)=AgentToolSessions.open(agent,ApiKeyVault(context).get(TOKEN).orEmpty())
    fun environment(context: Context, agent: String): Map<String,String> = if(transportEnabled(context,agent))
        ApiKeyVault(context).get(TOKEN)?.let { mapOf("MH_TOOLS_TOKEN" to scopedToken(it,agent)) } ?: emptyMap() else emptyMap()
    val harnesses = listOf("claude","antigravity","deepseek") + com.jarves.mh.runtime.PhoneAgents.all.map { it.id }
    fun scopedToken(secret: String, agent: String): String {
        require(agent in harnesses)
        val mac=javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(),"HmacSHA256"))
        return mac.doFinal("harness:$agent".toByteArray()).joinToString("") { "%02x".format(it) }
    }
    /** Revoking the per-harness switch invalidates tokens already held by running children. */
    fun authorizedToken(context: Context, header: String?, secret: String?): String? {
        if(secret.isNullOrBlank()) return null
        AgentToolSessions.resolve(header,secret)?.takeIf {transportEnabled(context,it.agent)}?.let {return it.token}
        if(com.jarves.mh.connections.ApiAuth.accepts(header,secret)) return secret
        return harnesses.firstNotNullOfOrNull { agent ->
            scopedToken(secret,agent).takeIf { transportEnabled(context,agent) && com.jarves.mh.connections.ApiAuth.accepts(header,it) }
        }
    }
    @Synchronized fun prepare(context: Context, agent: String, rootfs: java.io.File): java.io.File? {
        com.jarves.mh.instructions.AgentContextStore(context).prepareGlobalFiles(rootfs)
        if(!transportEnabled(context,agent)) return null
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
        val bytes=context.assets.open("tools/mh").use {it.readBytes()}
        if(!script.isFile || !script.readBytes().contentEquals(bytes)) {
            val pending=java.io.File.createTempFile("mh-install-",".pending",script.parentFile)
            try {
                pending.writeBytes(bytes)
                check(pending.setExecutable(true,false)) { "Cannot prepare mh executable" }
                check(pending.renameTo(script)) { "Cannot install mh executable" }
            } finally {pending.delete()}
        } else check(script.setExecutable(true,false)) { "Cannot install mh executable" }
        context.getSharedPreferences("capability-tools",0).edit().putString("status:$agent","mh installed; instructions injected · ${java.util.Date()}").apply()
        return null
    }
    fun claudeArgs(file: java.io.File?): List<String> = if(file==null) emptyList() else listOf("--mcp-config","/tmp/${file.name}")
    fun prompt(context: Context, agent: String): String {
        if(!transportEnabled(context,agent)) return ""
        val plugins="External MCP plugins: discover authorized plugins with mh call plugins.list '{}'; use plugins.tools with pluginId to inspect permitted tool schemas, then plugins.call with pluginId, tool and arguments. Permissions are enforced per agent by kage, including revocation during a running turn.\n"
        if(!enabled(context,agent)) return plugins
        return """
            kage app tools: http://127.0.0.1:8765/mcp (authenticated loopback).
            Use the installed shell command `mh tools` to discover tools before guessing names or parameters.
            Call with `mh call <name> '<json>'`, for example: mh call nex.notes.list '{}'.
            The command returns JSON and exits nonzero on failure. Its token comes from MH_TOOLS_TOKEN; never print or persist it. Writes have real effects: obey the user's scope. Code-project operations require an existing projectId. cloudpc_* tools operate on the shared Linux Cloud PC, not this phone. Use /data/workspace paths; cloudpc_exec submits jobs then polls by job_id and since cursor. cloudpc_screenshot returns real base64 PNG pixels. Read failure reasons before retrying. Stop affects every agent on the machine.
        """.trimIndent()+"\n"+plugins
    }
}
