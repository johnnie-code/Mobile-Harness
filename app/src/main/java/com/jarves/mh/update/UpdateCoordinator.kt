package com.jarves.mh.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.jarves.mh.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Small durable state shared by foreground checks and WorkManager. No notifications. */
object UpdateCoordinator {
    private const val PREFS = "native-app-update"
    private val available = MutableStateFlow<AppUpdateInfo?>(null)
    private val failures = MutableStateFlow<String?>(null)
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun observe(context: Context): StateFlow<AppUpdateInfo?> {
        if (BuildConfig.IS_PLAY_BUILD) { available.value = null; return available }
        available.value = runCatching {
            val json = prefs(context).getString("ready", null) ?: return@runCatching null
            UpdateMetadata.parse(json, BuildConfig.APP_VARIANT, BuildConfig.VERSION_CODE.toLong())
                ?.takeIf { it.minSdk <= android.os.Build.VERSION.SDK_INT && AppUpdater(context).verifiedCached(it) }
        }.getOrNull()
        return available
    }

    fun schedule(context: Context) {
        if (BuildConfig.IS_PLAY_BUILD) return
        val periodic = PeriodicWorkRequestBuilder<AppUpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "native-app-update-periodic", ExistingPeriodicWorkPolicy.KEEP, periodic,
        )
        check(context)
    }

    fun check(context: Context, manifestUrlOverride: String = "") {
        if (BuildConfig.IS_PLAY_BUILD) return
        val request = OneTimeWorkRequestBuilder<AppUpdateWorker>()
            .setInputData(androidx.work.Data.Builder().putString("manifestUrl", manifestUrlOverride).build())
            .setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "native-app-update-check", ExistingWorkPolicy.KEEP, request,
        )
    }

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build()

    internal fun ready(context: Context, info: AppUpdateInfo) {
        prefs(context).edit().putString("ready", UpdateMetadata.encode(info)).remove("error").apply()
        available.value = info
        failures.value = null
    }

    internal fun error(context: Context, message: String) {
        prefs(context).edit().putString("error", message).apply()
        failures.value = message
    }

    fun observeErrors(context: Context): StateFlow<String?> {
        failures.value = lastError(context)
        return failures
    }

    fun lastError(context: Context): String? = prefs(context).getString("error", null)

    /** Persist before opening: one unsolicited prompt per version, across process death. */
    fun claimPrompt(context: Context, version: Long): Boolean = synchronized(this) {
        val store = prefs(context)
        if (store.getLong("prompted", 0) >= version || store.getLong("deferred", 0) >= version) false
        else store.edit().putLong("prompted", version).commit()
    }

    fun defer(context: Context, version: Long) {
        prefs(context).edit().putLong("deferred", version).apply()
    }

    fun recordInstall(context: Context, status: Int, message: String?) {
        prefs(context).edit().putInt("installStatus", status)
            .putString("installMessage", message).apply()
        if (status != android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
            prefs(context).edit().putBoolean("reopen", false).apply()
        }
        if (status == android.content.pm.PackageInstaller.STATUS_SUCCESS) {
            prefs(context).edit().remove("error").apply()
            failures.value = null
        }
        if (status != android.content.pm.PackageInstaller.STATUS_SUCCESS &&
            status != android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION) {
            error(context, message ?: "Installation cancelled or failed. Retry from the update entry.")
        }
    }

    fun beginInstall(context: Context) {
        prefs(context).edit().putBoolean("reopen", true).commit()
    }

    fun installStartFailed(context: Context, message: String) {
        recordInstall(context, android.content.pm.PackageInstaller.STATUS_FAILURE, message)
    }

    internal fun replaced(context: Context) {
        val reopen = prefs(context).getBoolean("reopen", false)
        prefs(context).edit().remove("ready").remove("error").putBoolean("reopen", false)
            .putInt("installStatus", android.content.pm.PackageInstaller.STATUS_SUCCESS).apply()
        available.value = null
        java.io.File(context.filesDir, "updates").listFiles()?.forEach { it.delete() }
        if (reopen) runCatching {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

class AppUpdateWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        if (BuildConfig.IS_PLAY_BUILD) return Result.success()
        return try {
            val updater = AppUpdater(applicationContext, inputData.getString("manifestUrl").orEmpty())
            val info = updater.check() ?: return Result.success()
            updater.download(info) { downloaded, total ->
                // WorkManager progress survives recreation; do not write a database row
                // for every network buffer (roughly one update per MiB).
                if (downloaded == total || downloaded / 1_048_576 != (downloaded - 65_536).coerceAtLeast(0) / 1_048_576) {
                    setProgressAsync(androidx.work.Data.Builder()
                        .putLong("downloadedBytes", downloaded).putLong("totalBytes", total).build())
                }
            }
            UpdateCoordinator.ready(applicationContext, info)
            Result.success()
        } catch (error: Exception) {
            UpdateCoordinator.error(applicationContext, error.message ?: "Update failed")
            if (error is IOException && runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }
}
