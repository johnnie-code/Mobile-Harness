package com.jarves.mh.workbench

import com.jarves.mh.model.Project
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/** Independent, additive UI metadata. Never rewrites existing project or runtime storage. */
data class SavedPrompt(val id: String = UUID.randomUUID().toString(), val title: String, val body: String)
data class WorkbenchData(val favorites: Set<String> = emptySet(), val prompts: List<SavedPrompt> = emptyList())
enum class ProjectOrder { RECENT, NAME }

fun selectProjects(projects: List<Project>, query: String, favorites: Set<String>, onlyFavorites: Boolean, order: ProjectOrder): List<Project> {
    val words = query.trim().split(Regex("\\s+")).filter(String::isNotBlank)
    return projects.filter { project ->
        (!onlyFavorites || project.id in favorites) && words.all { word ->
            listOf(project.name, project.description, project.language).any { it.contains(word, ignoreCase = true) }
        }
    }.sortedWith(if (order == ProjectOrder.NAME) compareBy<Project> { it.name.lowercase(Locale.ROOT) }.thenBy { it.id }
        else compareByDescending<Project> { it.updatedAtMillis }.thenBy { it.id })
}

class WorkbenchStore(private val file: File) {
    @Synchronized fun load(): WorkbenchData {
        if (!file.exists()) return WorkbenchData()
        val json = JSONObject(file.readText())
        require(json.getInt("schema") == 1) { "Unsupported workbench data; original file retained" }
        val favorites = json.getJSONArray("favorites")
        val prompts = json.getJSONArray("prompts")
        return WorkbenchData((0 until favorites.length()).map { favorites.getString(it) }.toSet(),
            (0 until prompts.length()).map { prompts.getJSONObject(it).let { row -> SavedPrompt(row.getString("id"), row.getString("title"), row.getString("body")) } })
    }
    @Synchronized fun save(data: WorkbenchData) {
        // Refuse to overwrite unreadable or future-format metadata.
        load()
        require(data.prompts.size <= 100 && data.prompts.map { it.id }.distinct().size == data.prompts.size)
        require(data.prompts.all { it.title.isNotBlank() && it.title.length <= 100 && it.body.isNotBlank() && it.body.length <= 16000 })
        file.parentFile?.mkdirs()
        val json = JSONObject().put("schema", 1).put("favorites", JSONArray(data.favorites.sorted()))
            .put("prompts", JSONArray(data.prompts.map { JSONObject().put("id", it.id).put("title", it.title).put("body", it.body) }))
        val temp = File(file.path + ".tmp")
        try {
            temp.outputStream().use { stream -> stream.write(json.toString().toByteArray(Charsets.UTF_8)); stream.fd.sync() }
            java.nio.file.Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } finally { temp.delete() }
    }
}

val promptStarters = listOf(
                    SavedPrompt("starter-plan", "Plan a change", "Explore this project and propose a small, testable plan for this change: \nInclude the files involved, risks, and a way to verify the result. Wait for my review before editing."),
                    SavedPrompt("starter-review", "Review before shipping", "Review the current changes for correctness, security, and regressions. Prioritize actionable findings with file references. Explain what is tested and what still needs verification."),
                    SavedPrompt("starter-debug", "Investigate a bug", "Help me investigate this issue: \nExpected behavior: \nActual behavior: \nSteps to reproduce: \nInspect the relevant code, identify the likely cause, and suggest the smallest fix with a regression test.")
                )
