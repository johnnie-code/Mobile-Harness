package com.jarves.mh.instructions

import android.content.Context
import java.io.File
import java.security.MessageDigest

/** App-owned documents. Imported skills are text instructions, never executable installers. */
class AgentContextStore(context: Context) {
    private val root = File(context.filesDir, "agent-context")
    private val prefs = context.getSharedPreferences(PREFERENCES, 0)
    data class Skill(val id: String, val name: String, val scope: String, val text: String)
    private fun key(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun document(name: String): File {
        require(name in listOf("USER.md", "AGENTS.md"))
        return File(root, name)
    }
    fun read(name: String) = document(name).takeIf { it.isFile }?.readText().orEmpty()
    fun versions(name: String): List<File> { document(name); return File(root, "history/$name").listFiles().orEmpty().sortedByDescending { it.name } }
    @Synchronized fun save(name: String, text: String) {
        require(!text.contains(ManagedInstructions.START) && !text.contains(ManagedInstructions.END)) { "kage marker lines are reserved for synchronization" }
        require(text.length <= MAX_TEXT) { "Document exceeds 65,536 characters" }
        val file = document(name)
        if (read(name) == text) return
        val history = File(root, "history/$name").apply { mkdirs() }
        val version = File.createTempFile("${System.currentTimeMillis()}-", ".md", history)
        version.writeText(text)
        file.parentFile!!.mkdirs()
        val pending = File(file.parentFile, "$name.pending")
        pending.writeText(text)
        check(pending.renameTo(file)) { "Could not save $name" }
    }
    fun importSkill(name: String, text: String, project: String? = null) {
        require(name.isNotBlank() && name.length <= 100) { "Use a skill name of 1–100 characters" }
        require(text.isNotBlank() && text.length <= MAX_TEXT) { "Skill must contain 1–65536 characters" }
        val dir = File(root, "skills/${if(project.isNullOrBlank()) "global" else "projects/${key(project)}"}/${key(name.trim())}").apply { mkdirs() }
        File(dir, "SKILL.md").writeText(text)
        File(dir, "name.txt").writeText(name.trim())
        prefs.edit().putLong("skills-revision", System.nanoTime()).apply()
    }
    fun skills(project: String? = null): List<Skill> = buildList {
        fun collect(dir: File, scope: String) {
            dir.listFiles().orEmpty().filter { it.isDirectory && File(it,"SKILL.md").isFile }.sortedBy { it.name }.forEach {
                add(Skill("$scope/${it.name}", File(it,"name.txt").takeIf { f -> f.isFile }?.readText() ?: it.name, scope, File(it,"SKILL.md").readText()))
            }
        }
        collect(File(root,"skills/global"),"global")
        if(!project.isNullOrBlank()) collect(File(root,"skills/projects/${key(project)}"),"project:${key(project)}")
    }
    fun enabled(agent: String, skill: Skill) = prefs.getBoolean("$agent:${skill.id}", false)
    fun toggle(agent: String, skill: Skill, enabled: Boolean) { prefs.edit().putBoolean("$agent:${skill.id}",enabled).apply() }
    fun sources(agent: String, project: String?): List<Pair<String,String>> = buildList {
        listOf("USER.md","AGENTS.md").forEach { name -> read(name).takeIf { it.isNotBlank() }?.let { add("global/$name" to it) } }
        skills(project).filter { enabled(agent,it) }.forEach { add("skills/${it.scope}/${it.name}/SKILL.md" to it.text) }
    }
    fun prompt(agent: String, project: String?): String {
        val sources = sources(agent,project)
        if(sources.isEmpty()) return ""
        return "Owner-managed instructions follow. Resolve instruction conflicts in this order: USER.md, global AGENTS.md, project AGENTS.md, per-agent instructions. Skills are reusable guidance; obey the user's current request.\n" +
            sources.joinToString("\n\n") { (source,text) -> "--- Instruction source: $source ---\n$text\n--- End instruction source ---" } + "\n\n"
    }
    fun managedBlock(agent: String = ""): String {
        val values = sources(agent, null)
        if (values.isEmpty()) return ""
        return "Resolve conflicts in this order: USER.md → global AGENTS.md → project AGENTS.md → per-agent instructions. The current user request takes precedence.\n\n" +
            values.joinToString("\n\n") { (source,text) -> "## $source\n$text" }
    }
    /** Called independently of app-tools permission, before every local agent spawn. */
    fun prepareGlobalFiles(rootfs: File) {
        val block = managedBlock()
        listOf("root/.claude/CLAUDE.md","root/.codex/AGENTS.md","root/.config/mimocode/AGENTS.md","root/.AGENTS.md").forEach { path ->
            val file = File(rootfs,path)
            val previous = file.takeIf { it.isFile }?.readText().orEmpty()
            if(block.isBlank() && !previous.contains(ManagedInstructions.START)) return@forEach
            val merged = ManagedInstructions.merge(previous,block)
            if(merged != previous) { file.parentFile!!.mkdirs(); val pending=File(file.parentFile,"${file.name}.kage-pending");pending.writeText(merged);check(pending.renameTo(file)) { "Cannot update $path" } }
        }
    }
    companion object { const val PREFERENCES = "agent-context"; const val MAX_TEXT = 65536 }
}

object ManagedInstructions {
    const val START = "<!-- kage:owner-instructions:start -->"
    const val END = "<!-- kage:owner-instructions:end -->"
    fun merge(existing: String, block: String): String {
        require(!block.contains(START) && !block.contains(END)) { "kage marker lines are reserved for synchronization" }
        // A partial marker could be someone's hand-edited document. Refuse to truncate it.
        var rest=existing
        while(rest.contains(START)) {
            val start=rest.indexOf(START);val end=rest.indexOf(END,start+START.length)
            require(end>=0) { "Unclosed kage instruction marker; repair the file before running" }
            rest=rest.removeRange(start,end+END.length)
        }
        require(!rest.contains(END)) { "Unmatched kage instruction end marker" }
        if(block.isBlank()) return rest
        // Preserve all unmanaged bytes, including trailing newlines.
        return rest + START + "\n" + block.trimEnd() + "\n" + END
    }
    fun diff(before: String, after: String): String {
        if(before==after) return "No changes"
        return "--- saved\n+++ draft\n" + before.lines().joinToString("\n") { "- $it" } + "\n" + after.lines().joinToString("\n") { "+ $it" }
    }
}
