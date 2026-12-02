package com.jarves.mh.capabilities

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Keys an outside agent uses to reach this app.
 *
 * A key is shown once, at creation. Only its SHA-256 hash is stored, so a lost key is rotated rather than
 * recovered. The prefix is kept in the clear purely so a person can tell two keys apart in the list.
 *
 * The store is a plain interface on purpose: the rules below are the part worth testing, and they are
 * tested on the JVM without an Android runtime.
 */
interface KeyStorage {
    fun read(): String?
    fun write(value: String)
}

/** Why a request was let in or turned away. Each one maps to its own status and machine-readable code. */
enum class AuthOutcome(val status: Int, val code: String, val message: String) {
    OK(200, "OK", "Authorized"),
    MISSING(401, "AUTH_MISSING_KEY", "Send an API key as 'Authorization: Bearer <key>'"),
    MALFORMED(401, "AUTH_MALFORMED_HEADER", "The Authorization header is not a Bearer credential"),
    UNKNOWN(401, "AUTH_UNKNOWN_KEY", "This key is not one of this app's keys"),
    REVOKED(403, "AUTH_KEY_REVOKED", "This key was revoked in the app"),
    DISABLED(403, "AUTH_TOOLS_DISABLED", "Agent tools are switched off in the app"),
}

data class AuthCheck(val outcome: AuthOutcome, val keyId: String? = null, val label: String? = null)

data class IssuedKey(val id: String, val label: String, val prefix: String, val secret: String, val createdAt: Long)

data class KeyRecord(
    val id: String,
    val label: String,
    val prefix: String,
    val createdAt: Long,
    val lastUsedAt: Long?,
    val revokedAt: Long?,
) {
    val revoked: Boolean get() = revokedAt != null
}

class AgentApiKeyStore(
    private val storage: KeyStorage,
    private val now: () -> Long = System::currentTimeMillis,
    private val random: (Int) -> ByteArray = { n -> ByteArray(n).also { SecureRandom().nextBytes(it) } },
) {
    companion object {
        const val PREFIX = "mhk_"
        const val MAX_KEYS = 10
        fun hash(secret: String): String =
            MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).joinToString("") { "%02x".format(it) }
        /** Constant-time compare, so a wrong key cannot be discovered one byte at a time. */
        fun matches(secret: String, storedHash: String): Boolean =
            MessageDigest.isEqual(hash(secret).toByteArray(), storedHash.toByteArray())
    }

    private fun load(): MutableList<JSONObject> = runCatching {
        JSONArray(storage.read().orEmpty().ifBlank { "[]" }).let { array ->
            MutableList(array.length()) { array.getJSONObject(it) }
        }
    }.getOrElse { mutableListOf() }

    private fun save(rows: List<JSONObject>) = storage.write(JSONArray(rows).toString())

    fun list(): List<KeyRecord> = load().map {
        KeyRecord(
            id = it.getString("id"),
            label = it.optString("label"),
            prefix = it.optString("prefix"),
            createdAt = it.optLong("createdAt"),
            lastUsedAt = it.optLong("lastUsedAt").takeIf { at -> at > 0 },
            revokedAt = it.optLong("revokedAt").takeIf { at -> at > 0 },
        )
    }

    /** Issues a key. The secret is returned once and never stored. */
    @Synchronized
    fun create(label: String): IssuedKey {
        val rows = load()
        require(rows.count { it.optLong("revokedAt") == 0L } < MAX_KEYS) { "Revoke a key before adding another" }
        val secret = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random(32))
        val id = java.util.UUID.randomUUID().toString()
        val at = now()
        rows += JSONObject()
            .put("id", id)
            .put("label", label.trim().ifBlank { "Agent key ${rows.size + 1}" }.take(60))
            .put("prefix", secret.take(PREFIX.length + 6))
            .put("hash", hash(secret))
            .put("createdAt", at)
            .put("lastUsedAt", 0L)
            .put("revokedAt", 0L)
        save(rows)
        val row = rows.last()
        return IssuedKey(id, row.getString("label"), row.getString("prefix"), secret, at)
    }

    /** Replaces a key's secret in place: same id and label, new credential, old one stops working. */
    @Synchronized
    fun rotate(id: String): IssuedKey? {
        val rows = load()
        val index = rows.indexOfFirst { it.optString("id") == id }
        if (index < 0) return null
        if (rows[index].optLong("revokedAt") > 0) return null
        val secret = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random(32))
        rows[index]
            .put("hash", hash(secret))
            .put("prefix", secret.take(PREFIX.length + 6))
            .put("createdAt", now())
            .put("lastUsedAt", 0L)
        save(rows)
        return IssuedKey(id, rows[index].getString("label"), rows[index].getString("prefix"), secret, now())
    }

    @Synchronized
    fun revoke(id: String): Boolean {
        val rows = load()
        val index = rows.indexOfFirst { it.optString("id") == id }
        if (index < 0 || rows[index].optLong("revokedAt") > 0) return false
        rows[index].put("revokedAt", now())
        save(rows)
        return true
    }

    /**
     * Checks a header. A revoked key reports REVOKED rather than UNKNOWN, because the difference is what
     * tells the caller to stop retrying and ask for a new key.
     */
    @Synchronized
    fun verify(header: String?): AuthCheck {
        if (header.isNullOrBlank()) return AuthCheck(AuthOutcome.MISSING)
        val value = header.trim()
        if (!value.startsWith("Bearer ", ignoreCase = true)) return AuthCheck(AuthOutcome.MALFORMED)
        val secret = value.substring(7).trim()
        if (secret.isEmpty()) return AuthCheck(AuthOutcome.MALFORMED)
        val rows = load()
        val index = rows.indexOfFirst { AgentApiKeyStore.matches(secret, it.optString("hash")) }
        if (index < 0) return AuthCheck(AuthOutcome.UNKNOWN)
        val row = rows[index]
        if (row.optLong("revokedAt") > 0) {
            return AuthCheck(AuthOutcome.REVOKED, row.optString("id"), row.optString("label"))
        }
        row.put("lastUsedAt", now())
        save(rows)
        return AuthCheck(AuthOutcome.OK, row.optString("id"), row.optString("label"))
    }
}

/** Android-backed store: keys live beside the other app secrets, never in a config file. */
object AgentApiKeys {
    private const val PREFS = "agent_api_keys"
    private const val SLOT = "keys"
    fun of(context: Context): AgentApiKeyStore {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AgentApiKeyStore(object : KeyStorage {
            override fun read(): String? = preferences.getString(SLOT, null)
            override fun write(value: String) {
                check(preferences.edit().putString(SLOT, value).commit()) { "Cannot save the key list" }
            }
        })
    }
}
