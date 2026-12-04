package com.jarves.mh.pocketforge

import android.content.Context
import com.jarves.mh.data.ApiKeyVault

/**
 * Pocketforge connection settings.
 *
 * The endpoint is not a secret, so it lives in a plain preference file. The bearer token is a
 * credential and goes through [ApiKeyVault], the same Keystore-backed AES-GCM store the model
 * provider keys use — never into SharedPreferences in the clear, never into logs.
 */
class PocketforgeSettings(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences("pocketforge_settings", Context.MODE_PRIVATE)
    private val vault = ApiKeyVault(context.applicationContext)

    init {
        // pf5/dev used the same encrypted vault entry and a different preference file.
        if (!preferences.contains(KEY_ENDPOINT)) {
            val legacy = context.getSharedPreferences("pocketforge", Context.MODE_PRIVATE)
            legacy.getString("base_url", null)?.takeIf { it.isNotBlank() }?.let {
                preferences.edit().putString(KEY_ENDPOINT, it.trim().trimEnd('/').removeSuffix("/mcp").removeSuffix("/api")).apply()
            }
        }
    }

    var endpoint: String
        get() = preferences.getString(KEY_ENDPOINT, null)?.takeIf { it.isNotBlank() }
            ?: PocketforgeClient.DEFAULT_ENDPOINT
        set(value) = preferences.edit().putString(KEY_ENDPOINT, value.trim()).apply()

    /** Repository the “new session” form starts with, e.g. `johnnie-code/GN-app`. */
    var lastRepository: String
        get() = preferences.getString(KEY_REPOSITORY, null).orEmpty()
        set(value) = preferences.edit().putString(KEY_REPOSITORY, value.trim()).apply()

    var lastSessionId: String
        get() = preferences.getString(KEY_SESSION, null).orEmpty()
        set(value) = preferences.edit().putString(KEY_SESSION, value.trim()).apply()

    fun token(): String? = vault.get(VAULT_PROVIDER)

    fun hasToken(): Boolean = !vault.get(VAULT_PROVIDER).isNullOrBlank()

    fun saveToken(raw: String) {
        val secret = raw.trim()
        if (secret.isBlank()) return
        vault.put(VAULT_PROVIDER, secret)
    }

    fun clearToken() = vault.remove(VAULT_PROVIDER)

    fun client(): PocketforgeClient = PocketforgeClient(
        endpointProvider = { endpoint },
        tokenProvider = { token() },
    )

    private companion object {
        const val KEY_ENDPOINT = "endpoint"
        const val KEY_REPOSITORY = "last_repository"
        const val KEY_SESSION = "last_session"
        const val VAULT_PROVIDER = "pocketforge"
    }
}
