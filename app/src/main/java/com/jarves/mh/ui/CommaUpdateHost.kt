package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.util.Locale

internal enum class UpdateAction { DOWNLOAD, INSTALL, PERMISSION, NONE }
/** Shared action policy for every update entry point; no activity or network dependency. */
internal object UpdatePresentation {
    fun action(status: AppUpdateStatus?): UpdateAction = when (status) {
        AppUpdateStatus.DOWNLOADING, AppUpdateStatus.INSTALLING -> UpdateAction.NONE
        AppUpdateStatus.READY -> UpdateAction.INSTALL
        AppUpdateStatus.PERMISSION_REQUIRED -> UpdateAction.PERMISSION
        else -> UpdateAction.DOWNLOAD
    }
    fun fraction(bytes: Long, total: Long): Float = if (total > 0) (bytes.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else 0f
    fun megabytes(bytes: Long): String = String.format(Locale.US, "%.1f", bytes / 1_000_000.0)
}

/** One global surface, also used by About; never takes the user out to a browser. */
@Composable
internal fun CommaUpdateHost(state: AppUiState, model: MainViewModel) {
    val context = LocalContext.current
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.appUpdateInstallerReturned() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.appUpdateInstallerReturned() }
    val info = state.appUpdate ?: return
    if (!state.appUpdateVisible) return
    val status = state.appUpdateStatus
    val downloading = status == AppUpdateStatus.DOWNLOADING
    val installing = status == AppUpdateStatus.INSTALLING
    val action = UpdatePresentation.action(status)
    AlertDialog(
        onDismissRequest = { if (!downloading && !installing) model.dismissAppUpdate() },
        shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("A new version of the app is available", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${info.versionName} · ${UpdatePresentation.megabytes(info.sizeBytes)} MB", style = MaterialTheme.typography.bodyMedium)
                if (info.notes.isNotBlank()) Text(info.notes, style = MaterialTheme.typography.bodySmall)
                if (downloading) {
                    val total = state.appUpdateTotalBytes
                    val bytes = state.appUpdateDownloadedBytes
                    val fraction = UpdatePresentation.fraction(bytes, total)
                    if(total>0) {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Text("${(fraction * 100).toInt()}% · ${UpdatePresentation.megabytes(bytes)} MB of ${UpdatePresentation.megabytes(total)} MB",
                        style = MaterialTheme.typography.bodySmall)
                    } else Text("Connecting to download…",style=MaterialTheme.typography.bodySmall)
                }
                if (status == AppUpdateStatus.READY) Text("Download verified. Ready to install.", style = MaterialTheme.typography.bodySmall)
                if (status == AppUpdateStatus.PERMISSION_REQUIRED) Text("Allow Kage to install apps in Android Settings, then return here and tap Install new version.", style = MaterialTheme.typography.bodySmall)
                if (installing) Text("Finish installing in the Android installer. If you cancel, the download stays ready.", style = MaterialTheme.typography.bodySmall)
                state.appUpdateError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (action != UpdateAction.NONE) Button(onClick = {
                when (action) {
                    UpdateAction.DOWNLOAD -> model.downloadAppUpdate()
                    UpdateAction.PERMISSION -> permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                    UpdateAction.INSTALL -> model.prepareAppUpdateInstall { file ->
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        installer.launch(Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            putExtra(Intent.EXTRA_RETURN_RESULT, true)
                        })
                    }
                    else -> Unit
                }
            }) { Text(when(action) { UpdateAction.DOWNLOAD -> if (status == AppUpdateStatus.ERROR) "Retry" else "Update now"; UpdateAction.INSTALL -> "Install new version"; UpdateAction.PERMISSION -> "Grant permission"; else -> "" }) }
        },
        dismissButton = {
            if (!installing) TextButton(onClick = { if (downloading) model.cancelAppUpdateDownload() else model.dismissAppUpdate() }) { Text(if (downloading) "Cancel" else "Later") }
        },
    )
}
