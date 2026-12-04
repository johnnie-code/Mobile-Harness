package com.jarves.mh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.capabilities.AgentApiKeys
import com.jarves.mh.capabilities.IssuedKey
import com.jarves.mh.capabilities.KeyRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Agent API keys: one tap to make a key, one tap to rotate or revoke it. No fields, no setup screen.
 *
 * The key is shown once, in a sheet the person has to dismiss, because it cannot be recovered afterwards.
 */
@Composable
internal fun AgentApiKeysContent() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val store = remember { AgentApiKeys.of(context) }
    var keys by remember { mutableStateOf<List<KeyRecord>>(emptyList()) }
    var issued by remember { mutableStateOf<IssuedKey?>(null) }
    var pendingRevoke by remember { mutableStateOf<KeyRecord?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            keys = withContext(Dispatchers.IO) { store.list() }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WorkbenchHeading("Access & security", "Agent API keys", "Create, rotate and revoke access from one place.")
        Text(
            "Let an outside agent drive this app over MCP: projects, files, builds, skills, plugins, Cloud PC. " +
                "The listener is loopback only, so another machine reaches it with adb forward tcp:8765 tcp:8765.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedButton(onClick = {
            scope.launch {
                val created = withContext(Dispatchers.IO) { runCatching { store.create("Agent key ${keys.size + 1}") } }
                created.onSuccess { issued = it; notice = null; reload() }
                created.onFailure { notice = it.message ?: "Could not create a key" }
            }
        }) { Text("Create a key") }

        notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

        if (keys.isEmpty()) {
            Text("No keys yet. Nothing can reach the app until you make one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        keys.forEach { key ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.padding(end = 8.dp)) {
                    Text(key.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        buildString {
                            append(key.prefix)
                            append("…  ")
                            append(if (key.revoked) "revoked" else key.lastUsedAt?.let { "used " + stamp(it) } ?: "never used")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (key.revoked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!key.revoked) {
                        TextButton(onClick = {
                            scope.launch {
                                val rotated = withContext(Dispatchers.IO) { store.rotate(key.id) }
                                issued = rotated
                                reload()
                            }
                        }) { Text("Rotate") }
                        TextButton(onClick = { pendingRevoke = key }) { Text("Revoke") }
                    }
                }
            }
        }

        Text(
            "Limits: calls and SMS need their Android permissions granted; screen control needs Accessibility enabled by hand; " +
                "provider, Git and Cloud PC actions use accounts already signed in. /v1/ledger lists every endpoint and where it reaches.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    issued?.let { key ->
        AlertDialog(
            onDismissRequest = { issued = null },
            title = { Text("Key ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Copy it now. Only its hash is stored, so it cannot be shown again.", style = MaterialTheme.typography.bodySmall)
                    Surface(shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Text(key.secret, Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(key.secret)); issued = null }) { Text("Copy and close") } },
            dismissButton = { TextButton(onClick = { issued = null }) { Text("Close") } },
        )
    }

    pendingRevoke?.let { key ->
        AlertDialog(
            onDismissRequest = { pendingRevoke = null },
            title = { Text("Revoke ${key.label}?") },
            text = { Text("Anything using this key stops working immediately. Make a new key to restore access.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { store.revoke(key.id) }
                        pendingRevoke = null
                        reload()
                    }
                }) { Text("Revoke") }
            },
            dismissButton = { TextButton(onClick = { pendingRevoke = null }) { Text("Keep it") } },
        )
    }
}

private fun stamp(millis: Long): String =
    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(millis))
