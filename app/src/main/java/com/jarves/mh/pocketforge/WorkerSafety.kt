package com.jarves.mh.pocketforge

import java.io.File
import java.net.URI

class WorkerFailure(val code: String, message: String, val details: org.json.JSONObject? = null) : Exception(message)

/** Canonical resolution also checks existing ancestors when the destination does not exist. */
internal fun workerPath(root: File, path: String): File {
    if (File(path).isAbsolute || path.split('/', '\\').any { it == ".." })
        throw WorkerFailure("INVALID_INPUT", "Path must be relative and cannot traverse parents")
    val base = root.canonicalFile
    val child = File(base, path).canonicalFile
    if (!child.toPath().startsWith(base.toPath()))
        throw WorkerFailure("INVALID_INPUT", "Path escapes the project workspace")
    return child
}

internal fun previewPath(path: String): String {
    val uri = runCatching { URI(path) }.getOrNull()
        ?: throw WorkerFailure("INVALID_INPUT", "Invalid preview path")
    if (uri.isAbsolute || uri.rawAuthority != null || path.startsWith("/") || '\\' in path ||
        path.any { it == '\r' || it == '\n' })
        throw WorkerFailure("INVALID_INPUT", "Preview request requires a relative HTTP path")
    return if (path.startsWith('/')) path else "/$path"
}

/** A write-ahead journal: a started ID can never execute again, including after process death. */
internal class WorkerJournal(private val directory: File) {
    init { check(directory.mkdirs() || directory.isDirectory) }
    private fun file(id: String): File {
        if (!Regex("[A-Za-z0-9_-]{1,200}").matches(id))
            throw WorkerFailure("INVALID_INPUT", "Invalid job ID")
        return File(directory, id)
    }
    @Synchronized fun begin(id: String): Boolean {
        val target = file(id)
        if (target.exists()) return false
        java.io.FileOutputStream(target).use { it.write("started".toByteArray()); it.fd.sync() }
        return true
    }
    @Synchronized fun finish(id: String, completion: String) {
        val target = file(id)
        val temp = File(directory, "$id.tmp")
        java.io.FileOutputStream(temp).use { it.write(completion.toByteArray()); it.fd.sync() }
        check(temp.renameTo(target)) { "Cannot persist job completion" }
    }
    fun pending(): List<Pair<String, String>> = directory.listFiles().orEmpty()
        .filter { !it.name.endsWith(".tmp") }.map { it.name to it.readText() }
    fun acknowledge(id: String) { finish(id, "acknowledged") }
}

internal fun validateWorkerPayload(payload: org.json.JSONObject) {
    val operations = setOf("capability.list", "capability.invoke", "list", "create", "open", "files.list", "files.read", "files.write", "files.delete", "files.rename", "terminal", "build", "git",
        "preview.start", "preview.status", "preview.stop", "preview.request", "agent.start", "agent.status", "agent.stop")
    val operation = payload.optString("operation")
    if (operation !in operations) throw WorkerFailure("UNSUPPORTED", "Unsupported operation: $operation")
    if (payload.toString().toByteArray().size > 1200000) throw WorkerFailure("INVALID_INPUT", "Serialized payload exceeds 1.2 MB")
    val fields = setOf("operation", "projectId", "name", "path", "destination", "content", "command", "timeoutMs", "port", "prompt", "agent", "arguments")
    if (payload.keys().asSequence().any { it !in fields })
        throw WorkerFailure("INVALID_INPUT", "Unknown payload field; cwd and credentials are not accepted")

    for (field in fields - setOf("timeoutMs", "port", "arguments")) {
        if (payload.has(field) && payload.opt(field) !is String) throw WorkerFailure("INVALID_INPUT", "$field must be a string")
    }
    fun required(key: String) {
        if (payload.optString(key).isBlank()) throw WorkerFailure("INVALID_INPUT", "$key is required")
    }
    if (operation == "capability.invoke") {
        required("name")
        if(payload.has("arguments") && payload.opt("arguments") !is org.json.JSONObject) throw WorkerFailure("INVALID_INPUT","arguments must be an object")
        capabilityTimeout(payload)
        val args=payload.optJSONObject("arguments")
        if ((args ?: org.json.JSONObject()).toString().toByteArray(Charsets.UTF_8).size > 65536)
            throw WorkerFailure("INVALID_INPUT", "Capability arguments exceed 64 KiB")
        if(payload.optString("projectId").isNotBlank() && args?.has("projectId")==true && args.optString("projectId")!=payload.getString("projectId"))
            throw WorkerFailure("INVALID_INPUT","Capability projectId differs from job projectId")
    }
    if (operation !in setOf("list", "create", "capability.list", "capability.invoke")) required("projectId")
    if (operation == "create") required("name")
    if (operation in setOf("terminal", "build", "git", "preview.start")) required("command")
    if (operation in setOf("files.read", "files.write", "files.delete", "files.rename", "preview.request")) required("path")
    if (operation == "files.rename") required("destination")
    if (operation == "files.write" && !payload.has("content")) throw WorkerFailure("INVALID_INPUT", "content is required")
    if (operation == "agent.start") required("prompt")
    for ((field, range) in listOf("timeoutMs" to (if (operation == "capability.invoke") 1000L..3600000L else 100L..600000L), "port" to 1024L..65535L)) {
        if (payload.has(field)) {
            val value = payload.opt(field)
            if (value !is Number || value.toDouble() != value.toLong().toDouble() || value.toLong() !in range)
                throw WorkerFailure("INVALID_INPUT", "$field is out of range or not an integer")
        }
    }
    if (operation == "preview.start" && !payload.has("port")) throw WorkerFailure("INVALID_INPUT", "port is required")
    if (operation == "preview.request") previewPath(payload.getString("path"))
}

internal fun resolveWorkerProject(projects: List<com.jarves.mh.model.Project>, id: String): com.jarves.mh.model.Project =
    projects.firstOrNull { it.id == id }
        ?: throw WorkerFailure("PROJECT_NOT_FOUND", "No native project with ID $id")

/** Keep a result under the server's 2 MB limit; preserve metadata and report any dropped tail. */
internal fun boundWorkerResult(result: org.json.JSONObject): org.json.JSONObject {
    if (result.toString().toByteArray().size <= 1900000) return result
    for (key in result.keys().asSequence().toList()) {
        val value = result.opt(key)
        if (value is org.json.JSONArray) {
            val kept = org.json.JSONArray()
            var size = 0
            for (index in 0 until value.length()) {
                val item = value.get(index)
                size += item.toString().toByteArray().size + 1
                if (size > 1500000) break
                kept.put(item)
            }
            result.put(key, kept)
        } else if (value is String && value.length > 65536) {
            result.put(key, value.takeLast(65536))
        }
    }
    result.put("truncated", true)
    if (result.toString().toByteArray().size > 1900000) {
        // An unexpectedly large nested metadata object must not turn success into a failed post.
        return org.json.JSONObject().put("execution", "phone").put("projectId", result.opt("projectId"))
            .put("truncated", true).put("output", result.toString().takeLast(65536))
    }
    return result
}

/** Delete without walking symlinks. Root and outside targets are rejected before mutation. */
internal fun deleteWorkerPath(root: File, path: String) {
    workerPath(root, path)
    val file = File(root.canonicalFile, path).toPath().normalize().toFile()
    if (file == root.canonicalFile) throw WorkerFailure("INVALID_INPUT", "Cannot delete the project root")
    if (!java.nio.file.Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw WorkerFailure("INVALID_INPUT", "Path does not exist")
    java.nio.file.Files.walk(file.toPath()).use { paths ->
        paths.sorted(Comparator.reverseOrder()).forEach { java.nio.file.Files.delete(it) }
    }
}

internal fun renameWorkerPath(root: File, path: String, destination: String) {
    workerPath(root, path)
    workerPath(root, destination)
    val from = File(root.canonicalFile, path).toPath().normalize().toFile()
    val to = File(root.canonicalFile, destination).toPath().normalize().toFile()
    if (from == root.canonicalFile || to == root.canonicalFile) throw WorkerFailure("INVALID_INPUT", "Cannot rename or overwrite the project root")
    if (!java.nio.file.Files.exists(from.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw WorkerFailure("INVALID_INPUT", "Source does not exist")
    if (java.nio.file.Files.exists(to.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw WorkerFailure("INVALID_INPUT", "Destination already exists; overwriting is not permitted")
    if (to.toPath().startsWith(from.toPath())) throw WorkerFailure("INVALID_INPUT", "Cannot move a directory into itself")
    if (to.parentFile?.isDirectory != true) throw WorkerFailure("INVALID_INPUT", "Destination parent directory does not exist")
    java.nio.file.Files.move(from.toPath(), to.toPath())
}
