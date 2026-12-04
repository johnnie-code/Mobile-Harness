package com.jarves.mh.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.jarves.mh.BuildConfig
import com.jarves.mh.R
import com.jarves.mh.ui.AppStrings
import java.io.File
import java.security.MessageDigest

data class AppUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String,
    val minSdk: Int = 28,
)

class AppUpdater(
    private val context: Context,
    /**
     * Optional manifest URL override. When non-empty, used in place of
     * [BuildConfig.APP_UPDATE_MANIFEST_URL]. Debug builds populate this
     * from Settings → Update channel. Overrides must remain within this fork's
     * HTTPS releases; an installed debug build must never fetch another publisher's APK.
     */
    private val manifestUrlOverride: String = "",
) {
    private fun str(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        AppStrings.get(context, id, *args)

    fun check(): AppUpdateInfo? {
        if (BuildConfig.IS_PLAY_BUILD) return null
        // Overrides remain visible in Settings, but cannot redirect installed debug builds
        // to another publisher. Debug is the production signing variant of this app.
        val url = UpdateMetadata.requireOwnedUrl(
            manifestUrlOverride.ifBlank { BuildConfig.APP_UPDATE_MANIFEST_URL },
        )
        return UpdateTransfer().get(url).use { response ->
            if (response.code == 404) return null // No release published yet.
            if (!response.isSuccessful) throw java.io.IOException("Update HTTP ${response.code}")
            val body = response.body ?: throw java.io.IOException("Empty update metadata")
            val bytes = body.byteStream().use { it.readBytesLimited(256 * 1024) }
            UpdateMetadata.parse(bytes.toString(Charsets.UTF_8), BuildConfig.APP_VARIANT, installedVersion())
                ?.takeIf { it.minSdk <= Build.VERSION.SDK_INT }
        }
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            require(output.size() + count <= limit) { "Update metadata too large" }
            output.write(buffer, 0, count)
        }
    }

    @Suppress("DEPRECATION")
    private fun installedVersion(): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    private fun store() = UpdateDownloadStore(
        File(context.filesDir, "updates"), BuildConfig.APP_VARIANT,
        verifyApk = ::verifyApk,
    )

    fun download(info: AppUpdateInfo, cancellation: UpdateCancellation? = null, progress: (Long, Long) -> Unit): File {
        UpdateMetadata.requireOwnedUrl(info.apkUrl)
        require(UpdateMetadata.newer(info.versionCode, installedVersion())) { "Update is no longer newer" }
        return store().download(info, cancellation, progress)
    }

    internal fun verifiedCached(info: AppUpdateInfo): Boolean = store().verifiedCached(info)

    internal fun preparedApk(info: AppUpdateInfo): File {
        UpdateMetadata.requireOwnedUrl(info.apkUrl)
        return store().verifiedFile(info) ?: error("The downloaded APK is no longer valid. Download it again.")
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(apk: File, expectedVersionCode: Long) {
        // Android 9/10 archive parsing can leave signingInfo null, so also request the legacy
        // signatures and fall back to them rather than reporting a false key mismatch.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: error(str(R.string.rt_update_invalid_apk))
        check(archive.packageName == context.packageName) { str(R.string.rt_update_package_mismatch) }
        val archiveVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) archive.longVersionCode else archive.versionCode.toLong()
        check(archiveVersion == expectedVersionCode && archiveVersion > installedVersion()) { str(R.string.rt_update_version_mismatch) }
        val installed = context.packageManager.getPackageInfo(context.packageName, flags)
        val archiveSigners = signerDigests(archive)
        val installedSigners = signerDigests(installed)
        check(UpdateIntegrity.sameSigners(archiveSigners, installedSigners)) { str(R.string.rt_update_signature_mismatch) }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() } ?: info.signatures
        } else {
            info.signatures
        }
        return signers.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
