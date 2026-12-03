package com.jarves.mh.cloudpc

import org.json.JSONObject

internal fun pcDesktopReady(status: JSONObject): Boolean = status.optString("state") in setOf("ready", "running")

/** Diagnostics are explicit, bounded and must never echo the stored access key. */
internal fun redactPcDiagnostic(value: String, token: String?): String {
    val safe = token?.takeIf { it.isNotBlank() }?.let { value.replace(it, "[redacted]") } ?: value
    return safe.replace(Regex("(?i)(Bearer |api[_-]?key[=: ]+|token[=: ]+)[^\\s]+"), "$1[redacted]").takeLast(4000)
}
