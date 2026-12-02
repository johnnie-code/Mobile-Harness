package com.jarves.mh.kage

import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Private durable device history. No tokens are stored here. All mutations are serialized. */
class DeviceLedger internal constructor(private val root: File) {
    private val stateFile = File(root, "index.json")
    private var data: JSONObject
    private val revision = MutableStateFlow(0L)
    val changes = revision.asStateFlow()
    init {
        check(root.mkdirs() || root.isDirectory)
        // Preserve damaged history for diagnosis rather than silently replacing it.
        data = if (stateFile.exists()) JSONObject(stateFile.readText()) else JSONObject()
        require(data.optInt("schemaVersion", 1) == 1) { "Unsupported device history version" }
        data.put("schemaVersion", 1)
        // Remove incomplete copies left before a committed metadata write.
        val artifacts = rows("artifacts").map { it.optString("id") }.toSet()
        File(root, "artifacts").listFiles().orEmpty().filter { it.name !in artifacts }.forEach { it.deleteRecursively() }
        val snapshots = rows("tasks").map { it.optString("snapshot") }.toSet()
        File(root, "snapshots").listFiles().orEmpty().filter { it.name !in snapshots }.forEach { it.deleteRecursively() }
    }
    private fun array(key: String) = data.optJSONArray(key) ?: JSONArray().also { data.put(key, it) }
    private fun persist() {
        val temp = File(root, "index.tmp")
        FileOutputStream(temp).use { it.write(data.toString().toByteArray()); it.fd.sync() }
        check(temp.renameTo(stateFile)) { "Cannot save device history" }
        revision.value++
    }
    /** True while a recorded task is still running (not cancelled, not finished). */
    @Synchronized fun isActive(key: String): Boolean =
        rows("tasks").any { it.optString("key") == key && it.optString("control", "run") == "run" }

    @Synchronized fun rows(key: String): List<JSONObject> = array(key).let { a ->
        (0 until a.length()).map { JSONObject(a.getJSONObject(it).toString()) }.reversed()
    }
    /** Non-secret reconnect identifiers share the existing versioned atomic ledger. */
    @Synchronized fun saveCloudPcSession(row: JSONObject) {
        require(row.keys().asSequence().all { it in setOf("id","desktop","terminal","identity","event","job","ssh") || Regex("^cli-[a-z][a-z0-9-]{0,39}$").matches(it) })
        require(row.toString().length<=4096)
        val merged=rows("cloudpc").firstOrNull() ?: JSONObject()
        row.keys().forEach { merged.put(it,row.get(it)) }
        data.put("cloudpc",JSONArray().put(merged))
        persist()
    }
    @Synchronized fun cloudPcSessionId(kind: String): String {
        require(kind in setOf("desktop","terminal","ssh"))
        val row=rows("cloudpc").firstOrNull() ?: JSONObject().put("id","sessions")
        if(row.optString(kind).isBlank()) { row.put(kind,UUID.randomUUID().toString()); saveCloudPcSession(row) }
        return row.getString(kind)
    }
    private fun task(key: String) = array("tasks").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.getString("key") == key }
            ?: error("Task not found")
    }
    @Synchronized fun begin(key: String, id: String, payload: JSONObject, agent: String) {
        if (rows("tasks").any { it.optString("key") == key }) return
        val tasks = array("tasks")
        while (tasks.length() >= 500) {
            val index = (0 until tasks.length()).firstOrNull { tasks.getJSONObject(it).optString("status") !in setOf("starting", "executing", "paused", "pause requested", "cancel requested") } ?: error("Too many active tasks")
            val old = tasks.getJSONObject(index)
            if (old.has("snapshot")) File(root, "snapshots/${old.getString("snapshot")}").deleteRecursively()
            tasks.remove(index)
        }
        array("tasks").put(JSONObject().put("key", key).put("id", id).put("project", payload.optString("projectId"))
            .put("agent", agent).put("operation", payload.optString("operation"))
            .put("action", payload.optString("command", payload.optString("path", payload.optString("prompt"))).take(4096))
            .put("status", "starting").put("time", System.currentTimeMillis()).put("control", "run"))
        event(key, "starting", "")
    }
    @Synchronized fun event(key: String, status: String, output: String = "") {
        val t = task(key)
        t.put("status", status).put("updated", System.currentTimeMillis())
        if (output.isNotEmpty()) t.put("output", output.takeLast(8192))
        val activity = JSONObject(t.toString()).put("time", System.currentTimeMillis())
        activity.remove("result"); activity.remove("snapshotPaths"); activity.remove("snapshotRoot")
        array("activity").put(activity)
        val a = array("activity")
        val matching = (0 until a.length()).filter { a.getJSONObject(it).optString("agent") == t.optString("agent") && a.getJSONObject(it).optString("project") == t.optString("project") }
        matching.dropLast(100).reversed().forEach { a.remove(it) }
        while (a.length() > 1000) a.remove(0)
        persist()
    }
    @Synchronized fun result(key: String, completion: JSONObject) {
        task(key).put("result", if (completion.toString().length <= 32768) completion else JSONObject().put("truncated", true).put("tail", completion.toString().takeLast(32768)))
        event(key, if (completion.optJSONObject("result")?.optBoolean("cancelled") == true) "cancelled"
            else if (completion.has("error")) "failed" else "succeeded", completion.toString())
    }
    @Synchronized fun control(key: String, value: String) {
        require(value in setOf("run", "pause", "cancel"))
        check(task(key).optString("status") in setOf("starting", "executing", "paused", "pause requested", "cancel requested")) { "Task is no longer executing" }
        task(key).put("control", value)
        event(key, if (value == "pause") "pause requested" else if (value == "cancel") "cancel requested" else "executing")
    }
    @Synchronized fun control(key: String): String = task(key).optString("control", "run")
    @Synchronized fun accepting(): Boolean = data.optBoolean("accepting", true)
    @Synchronized fun accepting(value: Boolean) { data.put("accepting", value); persist() }
    @Synchronized fun interrupted(prefix: String = "") {
        rows("tasks").filter { it.optString("key").startsWith(prefix) && it.optString("status") in setOf("starting", "executing", "paused", "pause requested", "cancel requested") }
            .forEach { event(it.getString("key"), "interrupted", "Execution was interrupted. No automatic replay; restore a snapshot if available, then dispatch a new job.") }
    }
    @Synchronized fun capture(source: File, project: String, agent: String, operation: String): JSONObject {
        require(source.isFile) { "Artifact does not exist" }
        require(source.length() <= 256L * 1024 * 1024) { "Artifact exceeds 256 MiB" }
        val id = UUID.randomUUID().toString()
        val dir = File(root, "artifacts/$id").apply { check(mkdirs()) }
        val file = File(dir, source.name)
        try {
            source.inputStream().use { input -> FileOutputStream(file).use { out ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= 256L * 1024 * 1024) { "Artifact grew beyond 256 MiB" }
                    out.write(buffer, 0, read)
                }
                out.fd.sync()
            } }
            val meta = JSONObject().put("id", id).put("name", file.name).put("project", project).put("agent", agent)
                .put("operation", operation).put("size", file.length()).put("type", file.extension.lowercase())
                .put("time", System.currentTimeMillis())
            array("artifacts").put(meta); persist(); return JSONObject(meta.toString())
        } catch (error: Exception) {
            val artifacts = array("artifacts")
            for (index in artifacts.length() - 1 downTo 0) if (artifacts.getJSONObject(index).optString("id") == id) artifacts.remove(index)
            dir.deleteRecursively(); throw error
        }
    }
    @Synchronized fun diskUsage(): Pair<Long, Long> =
        File(root, "artifacts").walkTopDown().filter { it.isFile }.sumOf { it.length() } to
            File(root, "snapshots").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    @Synchronized fun artifact(id: String): File {
        val meta = rows("artifacts").firstOrNull { it.getString("id") == id } ?: error("Artifact not found")
        val file = File(root, "artifacts/$id/${meta.getString("name")}")
        check(file.isFile && file.length() == meta.getLong("size")) { "Artifact missing or changed" }
        return file
    }
    @Synchronized fun deleteArtifact(id: String) {
        val a = array("artifacts")
        val index = (0 until a.length()).firstOrNull { a.getJSONObject(it).getString("id") == id } ?: return
        check(File(root, "artifacts/$id").deleteRecursively()) { "Cannot delete artifact" }
        a.remove(index); persist()
    }
    private fun rollbackPath(workspace: File, path: String): File {
        val target = workerPath(workspace, path)
        var current = File(workspace.canonicalFile, path).absoluteFile
        while (current != workspace.canonicalFile) {
            require(!java.nio.file.Files.isSymbolicLink(current.toPath())) { "Rollback does not support symbolic links" }
            current = current.parentFile ?: error("Invalid checkpoint path")
        }
        return target
    }
    /** A bounded, no-symlink before-image for native file writes/deletes/renames only. */
    @Synchronized fun snapshot(key: String, workspace: File, paths: List<String>) {
        val snapshotId = UUID.randomUUID().toString()
        val dir = File(root, "snapshots/$snapshotId").apply { check(mkdirs()) }
        val entries = JSONArray()
        var bytes = 0L
        var count = 0
        try {
            paths.distinct().forEachIndexed { index, path ->
                val source = rollbackPath(workspace, path)
                require(source != workspace.canonicalFile) { "Cannot snapshot the project root" }
                val existed = source.exists()
                if (existed) source.walkTopDown().forEach { f ->
                    require(!java.nio.file.Files.isSymbolicLink(f.toPath())) { "Rollback does not support symbolic links" }
                    require(++count <= 2000) { "Rollback exceeds 2000 entries" }
                    if (f.isFile) bytes += f.length()
                    require(bytes <= 8 * 1024 * 1024) { "Rollback exceeds 8 MiB" }
                }
                if (existed) {
                    val copy = File(dir, "$index")
                    check(source.copyRecursively(copy))
                    copy.walkTopDown().filter { it.isFile }.forEach { saved -> FileOutputStream(saved, true).use { it.fd.sync() } }
                }
                entries.put(JSONObject().put("path", path).put("existed", existed).put("directory", source.isDirectory))
            }
            require(dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } <= 8L * 1024 * 1024) { "Files grew beyond the checkpoint limit" }
            task(key).put("snapshot", snapshotId).put("snapshotRoot", workspace.canonicalPath).put("snapshotPaths", entries)
            // Keep at most 32 MiB per project and 64 MiB overall, evicting oldest snapshots.
            val snapshots = rows("tasks").reversed().filter { it.has("snapshot") }.toMutableList()
            fun size(t: JSONObject) = File(root, "snapshots/${t.getString("snapshot")}").walkTopDown().filter { it.isFile }.sumOf { it.length() }
            while (snapshots.sumOf { size(it) } > 64L * 1024 * 1024 || snapshots.filter { it.optString("project") == task(key).optString("project") }.sumOf { size(it) } > 32L * 1024 * 1024) {
                val old = snapshots.removeAt(0)
                File(root, "snapshots/${old.getString("snapshot")}").deleteRecursively()
                task(old.getString("key")).remove("snapshot")
                task(old.getString("key")).remove("snapshotPaths")
                task(old.getString("key")).remove("snapshotRoot")
            }
            persist()
        } catch (error: Exception) {
            val t = task(key)
            if (t.optString("snapshot") == snapshotId) {
                t.remove("snapshot"); t.remove("snapshotRoot"); t.remove("snapshotPaths")
            }
            dir.deleteRecursively(); throw error
        }
    }
    @Synchronized fun rollback(key: String, workspace: File) {
        val t = task(key)
        check(t.optString("status") in setOf("succeeded", "failed", "cancelled", "interrupted", "rolled back")) { "Stop the task first" }
        check(workspace.canonicalPath == t.getString("snapshotRoot")) { "Project root has changed" }
        val entries = t.getJSONArray("snapshotPaths")
        // Validate every target before the first write.
        val targets = (0 until entries.length()).map { rollbackPath(workspace, entries.getJSONObject(it).getString("path")) }
        targets.forEach { check(it != workspace.canonicalFile) }
        (0 until entries.length()).forEach { index ->
            if (entries.getJSONObject(index).getBoolean("existed")) {
                check(File(root, "snapshots/${t.getString("snapshot")}/$index").exists()) { "Saved before-image is missing; current files were not changed" }
            }
        }
        targets.forEachIndexed { index, target ->
            val entry = entries.getJSONObject(index)
            if (target.exists()) deleteWorkerPath(workspace, entry.getString("path"))
            if (entry.getBoolean("existed")) check(File(root, "snapshots/${t.getString("snapshot")}/$index").copyRecursively(target, overwrite = true))
        }
        event(key, "rolled back", "Restored saved file contents. Later edits to these paths were overwritten.")
    }
    companion object {
        private val instances = mutableMapOf<String, DeviceLedger>()
        @Synchronized fun at(filesDir: File): DeviceLedger = instances.getOrPut(filesDir.canonicalPath) { DeviceLedger(File(filesDir, "device-ledger")) }
    }
}
