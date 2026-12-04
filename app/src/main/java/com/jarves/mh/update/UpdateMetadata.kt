package com.jarves.mh.update

import java.net.URI
import org.json.JSONObject

/** Existing artifacts/<variant> schema, with mandatory integrity and ownership fields. */
internal object UpdateMetadata {
    private const val REPOSITORY = "/johnnie-code/Mobile-Harness/releases/"

    fun requireOwnedUrl(value: String): String {
        val uri = URI(value)
        require(uri.scheme == "https" && uri.host == "github.com" &&
            uri.rawUserInfo == null && uri.port == -1 && uri.rawQuery == null &&
            uri.rawFragment == null && uri.rawPath.startsWith(REPOSITORY) &&
            !uri.rawPath.contains('%') && !uri.rawPath.contains("..")) {
            "Updates must come from johnnie-code/Mobile-Harness HTTPS releases"
        }
        return value
    }

    fun newer(candidate: Long, installed: Long): Boolean = candidate > 0 && candidate > installed

    fun parse(body: String, variant: String, installed: Long): AppUpdateInfo? {
        val root = JSONObject(body)
        val code = positiveLong(root, "versionCode")
        val name = root.getString("versionName").also { require(it.isNotBlank()) }
        val artifacts = root.optJSONObject("artifacts")
        val artifact = if (artifacts != null) artifacts.getJSONObject(variant)
            else root.optJSONObject(variant) ?: root
        val url = requireOwnedUrl(artifact.optString("url").ifBlank { artifact.getString("apkUrl") })
        val hash = artifact.getString("sha256").lowercase()
        require(hash.matches(Regex("[0-9a-f]{64}"))) { "Missing or invalid APK SHA-256" }
        val size = positiveLong(artifact, "sizeBytes")
        val minSdk = if (artifact.has("minSdk")) positiveLong(artifact, "minSdk") else 28L
        require(minSdk <= Int.MAX_VALUE)
        if (!newer(code, installed)) return null
        return AppUpdateInfo(code, name, url, hash, size, root.optString("notes"), minSdk.toInt())
    }

    private fun positiveLong(root: JSONObject, key: String): Long {
        val value = root.get(key)
        require(value is Number && value.toString().matches(Regex("[0-9]+"))) { "Invalid $key" }
        return requireNotNull(value.toString().toLongOrNull()).also { require(it > 0) }
    }

    fun encode(info: AppUpdateInfo): String = JSONObject().apply {
        put("versionCode", info.versionCode)
        put("versionName", info.versionName)
        put("apkUrl", info.apkUrl)
        put("sha256", info.sha256)
        put("sizeBytes", info.sizeBytes)
        put("notes", info.notes)
        put("minSdk", info.minSdk)
    }.toString()
}
