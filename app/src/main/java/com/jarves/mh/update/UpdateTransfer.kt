package com.jarves.mh.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Bounded HTTPS redirects; GitHub release assets are served by its CDN. */
internal class UpdateTransfer(private val client: OkHttpClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false)
    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()) {

    fun get(url: String, offset: Long = 0): Response {
        var current = url
        repeat(6) {
            val request = Request.Builder().url(current).header("Accept-Encoding", "identity")
            if (offset > 0) request.header("Range", "bytes=$offset-")
            val response = client.newCall(request.build()).execute()
            if (response.code !in listOf(301, 302, 303, 307, 308)) return response
            val next = response.header("Location")?.let { response.request.url.resolve(it) }
            response.close()
            require(next != null && next.isHttps && next.username.isEmpty() && next.password.isEmpty() &&
                ((next.host == "github.com" &&
                    next.encodedPath.startsWith("/johnnie-code/Mobile-Harness/releases/")) ||
                    next.host in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com",
                        "github-releases.githubusercontent.com"))) {
                "Unsafe update redirect"
            }
            current = next.toString()
        }
        throw IOException("Too many update redirects")
    }

    fun download(url: String, partial: File, size: Long, progress: (Long, Long) -> Unit) {
        require(size > 0)
        if (partial.length() > size) partial.delete()
        if (partial.isFile && partial.length() == size) return
        val offset = partial.length()
        get(url, offset).use { response ->
            val append = response.code == 206
            if (!response.isSuccessful) throw IOException("Update HTTP ${response.code}")
            if (append) {
                val range = response.header("Content-Range").orEmpty()
                require(range == "bytes $offset-${size - 1}/$size") { "Invalid resume range" }
            } else require(response.code == 200) { "Unexpected download response" }
            val body = response.body ?: throw IOException("Empty update response")
            var downloaded = if (append) offset else 0L
            body.byteStream().use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw IOException("Update interrupted")
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(count.toLong() <= size - downloaded) { "Update exceeds declared size" }
                        output.write(buffer, 0, count)
                        downloaded += count
                        progress(downloaded, size)
                    }
                    output.fd.sync()
                }
            }
            if (downloaded != size) throw IOException("Incomplete update download")
        }
    }
}

internal object UpdateIntegrity {
    fun sha256(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun matches(file: File, size: Long, hash: String): Boolean = file.isFile &&
        file.length() == size && sha256(file).equals(hash, ignoreCase = true)

    fun sameSigners(candidate: Set<String>, installed: Set<String>): Boolean =
        candidate.isNotEmpty() && candidate == installed
}
