package com.jarves.mh.cloudpc

import android.content.Context
import org.json.JSONObject

data class CloudCliEntry(val data: JSONObject) {
    val id=data.getString("id")
    val name=data.getString("name")
    val install=data.optString("install").takeUnless { it.isBlank() || it=="null" }
    val binary=data.optString("binary").takeUnless { it.isBlank() || it=="null" }
    val instructionFiles=data.optJSONArray("instruction_files")?.let { values -> (0 until values.length()).map {values.getString(it)} }.orEmpty()
    val desktop=data.getBoolean("desktop")
    val state=if(data.getString("state")=="available" && (install==null || binary==null)) "unavailable" else data.getString("state")
    val reason=if(state=="unavailable") "No verified install command/binary is available" else data.getString("reason")
    init {
        require(Regex("^[a-z][a-z0-9-]{0,39}$").matches(id))
        require(state in setOf("available","unverified","unavailable"))
        require(instructionFiles.all {it in setOf(".AGENTS.md", ".claude/CLAUDE.md", ".codex/AGENTS.md", ".config/mimocode/AGENTS.md")})
        require(binary==null || (!binary.startsWith('/') && binary.split('/').none {it==".."}))
    }
}
object CloudCliCatalog {
    fun parse(text: String): List<CloudCliEntry> {
        val json=JSONObject(text);require(json.getInt("version")==1)
        val rows=json.getJSONArray("agents");val result=(0 until rows.length()).map {CloudCliEntry(rows.getJSONObject(it))}
        require(result.distinctBy {it.id}.size==result.size)
        require(result.none {it.id in setOf("antigravity","claude","claude-code","deepseek","deepseek-harness")}) { "Existing harness must not be duplicated" }
        return result
    }
    fun load(context: Context)=context.assets.open("agents/cloud-cli.json").bufferedReader().use {parse(it.readText())}
}
