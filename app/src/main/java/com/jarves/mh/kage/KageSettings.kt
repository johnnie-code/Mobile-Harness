package com.jarves.mh.kage

import android.content.Context
import com.jarves.mh.data.ApiKeyVault

/**
 * Connection settings for the app's own API.
 *
 * Kage serves its API from this device, so the endpoint defaults to the loopback listener
 * rather than any hosted service. The bearer key is a credential and lives in
 * [ApiKeyVault], never in SharedPreferences and never in logs.
 */
class KageSettings(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences("kage_settings", Context.MODE_PRIVATE)
    private val vault = ApiKeyVault(context.applicationContext)

    /** Blank until a Kage host is configured: the app has no cloud endpoint of its own. */
    var endpoint: String
        get() = preferences.getString(KEY_ENDPOINT, "").orEmpty()
        set(value) = preferences.edit().putString(KEY_ENDPOINT, value.trim()).apply()

    /** Last harness session or repository used, so the forms reopen where you left them. */
    var lastSessionId: String
        get() = preferences.getString(KEY_SESSION, null).orEmpty()
        set(value) = preferences.edit().putString(KEY_SESSION, value.trim()).apply()

    var lastRepository: String
        get() = preferences.getString(KEY_REPOSITORY, null).orEmpty()
        set(value) = preferences.edit().putString(KEY_REPOSITORY, value.trim()).apply()

    fun token(): String? = vault.get(VAULT_PROVIDER)

    fun hasToken(): Boolean = !vault.get(VAULT_PROVIDER).isNullOrBlank()

    fun saveToken(raw: String) {
        val secret = raw.trim()
        if (secret.isBlank()) return
        vault.put(VAULT_PROVIDER, secret)
    }

    fun clearToken() = vault.remove(VAULT_PROVIDER)

    companion object {
        const val DEFAULT_ENDPOINT = "http://127.0.0.1:8765"
        private const val KEY_ENDPOINT = "endpoint"
        private const val VAULT_PROVIDER = "kage"
        private const val KEY_SESSION = "last_session"
        private const val KEY_REPOSITORY = "last_repository"
    }
}
