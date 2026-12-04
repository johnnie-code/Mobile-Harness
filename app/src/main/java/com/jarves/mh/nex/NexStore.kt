package com.jarves.mh.nex

import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** One versioned, atomic offline document. Unknown future versions are never overwritten. */
class NexStore(private val file: File) {
    private fun read(): JSONObject {
        if (!file.exists()) return JSONObject().put("schemaVersion", 1)
        val root = JSONObject(file.readText())
        if(root.has("schemaVersion")) require(root.get("schemaVersion") is Number && root.getDouble("schemaVersion") == root.getInt("schemaVersion").toDouble()) { "Invalid NEX schema version" }
        val version = root.optInt("schemaVersion", 0)
        require(version in 0..1) { "Unsupported NEX schema $version" }
        if (version == 0) root.put("schemaVersion", 1) // v0 used the same collections without a version.
        return root
    }
    private fun write(root: JSONObject) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { it.write(root.toString().toByteArray(Charsets.UTF_8)); it.fd.sync() }
        check(tmp.renameTo(file)) { "Could not persist NEX" }
    }
    private fun rows(root: JSONObject, kind: String): List<JSONObject> {
        require(kind in kinds) { "Unknown NEX collection" }
        require(!root.has(kind) || root.opt(kind) is JSONArray) { "Damaged NEX collection: $kind" }
        val a = root.optJSONArray(kind) ?: JSONArray()
        return (0 until a.length()).map { JSONObject(a.getJSONObject(it).toString()) }
    }
    @Synchronized fun list(kind: String, query: String = ""): List<JSONObject> = rows(read(), kind).filter {
        query.isBlank() || listOf("title", "body", "folder", "plan", "milestones").any { key -> it.optString(key).contains(query, true) }
    }
    @Synchronized fun get(kind: String, id: String): JSONObject = list(kind).firstOrNull { it.getString("id") == id }
        ?: throw NoSuchElementException("NEX item not found")
    @Synchronized fun save(kind: String, input: JSONObject): JSONObject {
        val root = read()
        val all = rows(root, kind)
        val id = input.optString("id").ifBlank { UUID.randomUUID().toString() }
        val old = all.firstOrNull { it.getString("id") == id }
        if (input.has("id")) require(old != null) { "Item does not exist" }
        val row = old ?: JSONObject().put("id", id).put("createdAt", System.currentTimeMillis())
        require(input.keys().asSequence().all { it in fields + "id" }) { "Unknown NEX field" }
        input.keys().forEach { key -> if (key != "id") row.put(key, input.get(key)) }
        require(row.optString("title").isNotBlank() && row.getString("title").length <= 500) { "Title required (max 500)" }
        require(row.toString().toByteArray(Charsets.UTF_8).size <= 65536) { "Item exceeds 64 KiB" }
        listOf("title", "body", "folder", "plan", "milestones", "projectId", "codeProjectId").forEach { if(row.has(it)) require(row.get(it) is String) { "$it must be text" } }
        if(row.has("pinned")) require(row.get("pinned") is Boolean)
        if(row.has("archived")) require(row.get("archived") is Boolean)
        if(row.has("progress")) require(row.get("progress") is Number && row.getDouble("progress") == row.getInt("progress").toDouble() && row.getInt("progress") in 0..100)
        if(row.has("priority")) require(row.get("priority") is Number && row.getDouble("priority") == row.getInt("priority").toDouble() && row.getInt("priority") in 0..3)
        if(row.has("dueAt")) require(row.get("dueAt") is Number && row.getDouble("dueAt") == row.getLong("dueAt").toDouble() && row.getLong("dueAt") >= 0)
        if(row.has("status")) require(row.getString("status") in if(kind == "tasks") taskStatuses else projectStatuses)
        val project = row.optString("projectId")
        if(project.isNotBlank()) require(rows(root, "projects").any { it.getString("id") == project }) { "Linked NEX project not found" }
        if(row.has("noteIds")) {
            val ids = row.getJSONArray("noteIds")
            require((0 until ids.length()).all { i -> rows(root, "notes").any { it.getString("id") == ids.getString(i) } }) { "Linked note not found" }
        }
        row.put("updatedAt", System.currentTimeMillis())
        check(all.size < 10000 || old != null) { "Collection is full" }
        root.put(kind, JSONArray(all.filterNot { it.getString("id") == id } + row)); write(root)
        return JSONObject(row.toString())
    }
    @Synchronized fun delete(kind: String, id: String) {
        val root = read(); get(kind, id)
        root.put(kind, JSONArray(rows(root, kind).filterNot { it.getString("id") == id }))
        if(kind == "projects") listOf("notes", "tasks").forEach { type -> root.put(type, JSONArray(rows(root, type).map { if(it.optString("projectId") == id) it.remove("projectId"); it })) }
        if(kind == "notes") root.put("projects", JSONArray(rows(root,"projects").map { p ->
            p.optJSONArray("noteIds")?.let { a -> p.put("noteIds", JSONArray((0 until a.length()).map { a.getString(it) }.filterNot { it == id })) }; p
        }))
        write(root)
    }
    /** Conversion commits both changes together, so an interrupted triage cannot lose a capture. */
    @Synchronized fun convert(id: String, target: String): JSONObject {
        require(target in listOf("notes", "projects", "tasks"))
        val root = read(); val capture = get("inbox", id)
        val row = JSONObject(capture.toString()).put("id", UUID.randomUUID().toString()).put("updatedAt", System.currentTimeMillis())
        check(rows(root,target).size < 10000) { "Collection is full" }
        root.put(target, JSONArray(rows(root,target) + row))
        root.put("inbox", JSONArray(rows(root,"inbox").filterNot { it.getString("id") == id }))
        write(root); return row
    }
    @Synchronized fun mergeBackup(source: File, codeProjectIds: Map<String,String> = emptyMap()) {
        if(!source.exists()) return
        val incoming=NexStore(source).read()
        val current=read()
        kinds.forEach { kind ->
            val merged=rows(current,kind).associateBy { it.getString("id") }.toMutableMap()
            rows(incoming,kind).forEach { row ->
                val codeId=row.optString("codeProjectId")
                codeProjectIds[codeId]?.let { row.put("codeProjectId",it) }
                val id=row.getString("id")
                if(merged[id]==null || row.optLong("updatedAt")>merged.getValue(id).optLong("updatedAt")) merged[id]=row
            }
            current.put(kind,JSONArray(merged.values.toList()))
        }
        write(current)
    }
    companion object {
        val kinds = listOf("inbox", "notes", "projects", "tasks")
        val fields = setOf("title", "body", "folder", "pinned", "archived", "status", "priority", "dueAt", "projectId", "codeProjectId", "plan", "milestones", "noteIds", "progress")
        val taskStatuses = listOf("todo", "doing", "done", "blocked")
        val projectStatuses = listOf("idea", "planned", "active", "done")
        private val instances = mutableMapOf<String,NexStore>()
        @Synchronized fun at(files: File): NexStore = instances.getOrPut(files.canonicalPath) { NexStore(File(files,"nex/workspace.json")) }
    }
}
