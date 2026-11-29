package com.jarves.mh.pocketforge

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Port comes only from the project's tracked preview. Caller data cannot choose an origin. */
internal fun requestWorkerPreview(port: Int, path: String): JSONObject {
    if (port !in 1024..65535) throw WorkerFailure("INVALID_INPUT", "Invalid tracked preview port")
    val relative = previewPath(path)
    val connection = URL("http://127.0.0.1:$port$relative").openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        val status = connection.responseCode
        val stream = if (status >= 400) connection.errorStream else connection.inputStream
        val bytes = stream?.use { source ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            while (buffer.size() < 262145) {
                val count = source.read(chunk, 0, minOf(chunk.size, 262145 - buffer.size()))
                if (count < 0) break
                buffer.write(chunk, 0, count)
            }
            buffer.toByteArray()
        } ?: byteArrayOf()
        return JSONObject().put("status", status)
            .put("headers", JSONObject(connection.headerFields.filterKeys { it != null }))
            .put("body", bytes.take(262144).toByteArray().toString(Charsets.UTF_8))
            .put("truncated", bytes.size > 262144)
    } finally { connection.disconnect() }
}
