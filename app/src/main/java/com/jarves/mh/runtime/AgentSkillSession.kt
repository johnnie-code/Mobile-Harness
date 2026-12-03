package com.jarves.mh.runtime

import android.content.Context
import com.jarves.mh.model.AgentKind
import java.io.File
import java.nio.file.Files
import org.json.JSONObject

/** Upstream managed MCP configuration, separate from the fork's plugin/skill transport. */
internal class AgentSkillSession private constructor(
    private val staging: File,
    val binds: List<Pair<File, String>>,
    val arguments: List<String>,
) : AutoCloseable {
    override fun close() { staging.deleteRecursively() }
    companion object {
        private const val sessionPath = "/opt/mobile-harness-skills-session"
        private const val agyMcpPath = "/root/.gemini/config/mcp_config.json"
        suspend fun prepare(context: Context, runtime: InstalledRuntime, kind: AgentKind): AgentSkillSession? {
            val managed = ManagedMcpServers(context).list().filter { it.enabled && kind in it.agents }
            if (kind == AgentKind.CLAUDE_CODE) File(runtime.rootfs, "root/.mobile-harness/mcp.json").delete()
            if (managed.isEmpty()) return null
            val staging = Files.createTempDirectory(context.cacheDir.toPath(), "agent-skills-").toFile()
            try {
                val binds = mutableListOf(staging to sessionPath)
                val servers = managed.mapNotNull { server ->
                    nativeMcpConfig(kind, server.config)?.let { server.name to it }
                }.toMap()
                val arguments = if (servers.isEmpty()) emptyList() else when (kind) {
                    AgentKind.CLAUDE_CODE -> {
                        File(staging, "mcp.json").writeText(mergeMcpConfigs("", servers))
                        val rules = managed.filter { it.allowClaudeTools && it.name in servers }.map { "mcp__${it.name}__*" }
                        buildList {
                            addAll(listOf("--mcp-config", "$sessionPath/mcp.json"))
                            if (rules.isNotEmpty()) addAll(listOf("--allowedTools", rules.joinToString(",")))
                        }
                    }
                    AgentKind.ANTIGRAVITY -> {
                        val existing = File(runtime.rootfs, agyMcpPath.removePrefix("/")).takeIf(File::isFile)?.readText().orEmpty()
                        val file = File(staging, "mcp.json").apply { writeText(mergeMcpConfigs(existing, servers)) }
                        binds += file to agyMcpPath
                        emptyList()
                    }
                    AgentKind.DEEPSEEK_HARNESS -> {
                        File(staging, "dsh-mcp.yaml").writeText(deepSeekMcpOverlay(servers))
                        listOf("--patch", "$sessionPath/dsh-mcp.yaml")
                    }
                    AgentKind.POCKETFORGE -> error("Managed MCP is configured for upstream agents only")
                }
                return AgentSkillSession(staging, binds, arguments)
            } catch (failure: Exception) { staging.deleteRecursively(); throw failure }
        }
    }
}

internal fun mergeSkillMcp(existing: String, name: String, server: JSONObject): String =
    mergeMcpConfigs(existing, mapOf(name to server))

internal fun mergeMcpConfigs(existing: String, incoming: Map<String, JSONObject>): String {
    val config = if (existing.isBlank()) JSONObject() else JSONObject(existing)
    val servers = if (config.has("mcpServers")) config.getJSONObject("mcpServers") else JSONObject()
    for ((name, server) in incoming) {
        check(!servers.has(name)) { "The MCP server name $name is already in use." }
        servers.put(name, server)
    }
    return config.put("mcpServers", servers).toString()
}

internal fun deepSeekSkillMcp(name: String, server: JSONObject): String =
    deepSeekMcpOverlay(mapOf(name to checkNotNull(nativeMcpConfig(AgentKind.DEEPSEEK_HARNESS, server))))
