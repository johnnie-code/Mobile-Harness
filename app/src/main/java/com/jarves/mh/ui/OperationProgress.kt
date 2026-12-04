package com.jarves.mh.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*

/** A stage fraction is never a measure of total setup completion. */
internal fun downloadFraction(downloaded: Long?, total: Long?, indeterminate: Boolean): Float? =
    if (!indeterminate && downloaded != null && total != null && total > 0 && downloaded in 0..total)
        downloaded.toDouble().div(total).toFloat() else null

@Composable
internal fun motionEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun enabled() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    var enabled by remember(resolver) { mutableStateOf(enabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = enabled() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return enabled
}

/** Stage text is announced on stage changes, never on every byte received. */
@Composable
internal fun OperationProgress(label: String, downloaded: Long? = null, total: Long? = null, indeterminate: Boolean = true) {
    val fraction = downloadFraction(downloaded, total, indeterminate)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KageSpace.xs)) {
        Text(label, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (fraction != null) {
            Text("Download · ${(fraction * 100).toInt()}% · $downloaded / $total bytes", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else if (motionEnabled()) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Text("Working…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
