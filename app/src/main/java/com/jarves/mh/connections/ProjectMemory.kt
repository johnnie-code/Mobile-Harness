package com.jarves.mh.connections

import org.json.JSONObject
import java.util.UUID

class ProjectMemory(private val records: WorkspaceRecords) {
    fun write(project: String, category: String, text: String, id: String=UUID.randomUUID().toString()) {
        require(project.isNotBlank() && text.isNotBlank())
        require(category in categories)
        records.put("memory",JSONObject().put("id",id).put("project",project).put("category",category).put("text",text.take(8000)))
    }
    fun search(project: String, query: String=""): List<JSONObject> = records.rows("memory").filter {
        it.optString("project")==project && (query.isBlank() || it.optString("text").contains(query,true) || it.optString("category").contains(query,true))
    }
    fun context(project: String): String = search(project).takeLast(20).joinToString("\n", "Project memory (user-maintained context):\n") { "${it.optString("category")}: ${it.optString("text")}" }.take(12000)
    companion object { val categories=listOf("architecture","decisions","preferences","conventions","lessons") }
}
