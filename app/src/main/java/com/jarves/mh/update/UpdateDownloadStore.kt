package com.jarves.mh.update

import java.io.File
import java.io.IOException

/** Serialized across foreground and background callers, with a durable version/digest key. */
internal class UpdateDownloadStore(
    private val directory: File,
    private val variant: String,
    private val transfer: UpdateTransfer = UpdateTransfer(),
    private val verifyApk: (File, Long) -> Unit,
) {
    private fun target(info: AppUpdateInfo) = File(
        directory, "mobile-harness-$variant-${info.versionCode}-${info.sha256}.apk",
    )

    fun verifiedCached(info: AppUpdateInfo): Boolean = synchronized(lock) {
        val file = target(info)
        runCatching {
            require(UpdateIntegrity.matches(file, info.sizeBytes, info.sha256))
            verifyApk(file, info.versionCode)
        }.onFailure { file.delete() }.isSuccess
    }

    /** Installation must never cause a network transfer, even if the cache disappeared. */
    fun verifiedFile(info: AppUpdateInfo): File? = synchronized(lock) {
        if (verifiedCached(info)) target(info) else null
    }

    fun download(info: AppUpdateInfo, cancellation: UpdateCancellation? = null, progress: (Long, Long) -> Unit): File = synchronized(lock) {
        cancellation?.check()
        require(info.versionCode > 0 && info.sha256.matches(Regex("[0-9a-fA-F]{64}")) && info.sizeBytes > 0)
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create update directory" }
        val target = target(info)
        val partial = File(target.path + ".part")
        // Never reuse partial bytes from a changed release, even if its tag was replaced.
        directory.listFiles()?.filter { it != target && it != partial }?.forEach { it.delete() }
        try {
            if (UpdateIntegrity.matches(target, info.sizeBytes, info.sha256)) {
                verifyApk(target, info.versionCode)
                progress(info.sizeBytes, info.sizeBytes)
                return@synchronized target
            }
            target.delete()
            transfer.download(info.apkUrl, partial, info.sizeBytes, cancellation, progress)
            require(UpdateIntegrity.matches(partial, info.sizeBytes, info.sha256)) { "Update checksum mismatch" }
            verifyApk(partial, info.versionCode)
            check(partial.renameTo(target)) { "Cannot prepare update APK" }
            target
        } catch (error: Exception) {
            // Keep a partial only for a transient transfer failure, never a validation failure.
            if (error !is IOException) { partial.delete(); target.delete() }
            throw error
        }
    }

    companion object { private val lock = Any() }
}
