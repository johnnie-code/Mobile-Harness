package com.jarves.mh.pocketforge

import com.jarves.mh.ui.WorkbenchCard as Card

import android.app.Application
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Device tools share the worker and its native project host, including while the screen is closed. */
@Composable
fun DeviceHub(destination: String = "Capabilities", snackbarHostState: SnackbarHostState? = null) {
    val context = LocalContext.current
    var loadRevision by remember { mutableIntStateOf(0) }
    val ledgerResult = remember(loadRevision) { runCatching { DeviceLedger.at(context.filesDir) } }
    val ledger = ledgerResult.getOrNull()
    if (ledger == null) {
        com.jarves.mh.ui.HarnessEmptyState(Icons.Default.History, "Device history could not be loaded.", "Retry", { loadRevision++ })
        return
    }
    val revision by ledger.changes.collectAsState()
    val usage by produceState(0L to 0L, revision) { value = withContext(Dispatchers.IO) { ledger.diskUsage() } }
    val running by PocketforgeWorkerService.isRunning.collectAsState()
    val model = remember { PhoneProjectHost.get(context.applicationContext as Application) }
    val native by model.state.collectAsState()
    val currentTask by PocketforgeWorkerService.currentTask.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = snackbarHostState ?: remember { SnackbarHostState() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var tab by rememberSaveable { mutableStateOf(destination) }
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableIntStateOf(0) }
    val busy = pending > 0
    var search by rememberSaveable { mutableStateOf("") }
    var agent by rememberSaveable { mutableStateOf("") }
    var project by rememberSaveable { mutableStateOf("") }
    var filters by rememberSaveable { mutableStateOf(false) }
    var oldest by rememberSaveable { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(50) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var download by remember { mutableStateOf<File?>(null) }
    var dispatch by rememberSaveable { mutableStateOf("{\"operation\":\"list\"}") }
    var schema by remember { mutableStateOf("") }
    fun work(block: suspend () -> String) {
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        pending++
        scope.launch {
            try { message = runCatching { block() }.getOrElse { it.message ?: "Operation failed" } }
            finally { pending-- }
            scope.launch { snackbar.showSnackbar(message.take(180)) }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = download
        if (uri != null && source != null) work {
            withContext(Dispatchers.IO) {
                check(source.isFile) { "Artifact missing" }
                context.contentResolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                    ?: error("Cannot open selected destination")
            }; "Artifact saved"
        }
        download = null
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.jarves.mh.ui.WorkbenchHeading("Device workspace", tab, "Follow your agents, review checkpoints and keep your artifacts close.")
            Text(when (tab) {
                "Artifact Vault" -> "Builds, files and exports from your agents."
                "Agent Activity" -> "Follow the work happening across your projects."
                "Task Checkpoints" -> "Review tasks and recover saved file changes."
                else -> "Manage this phone’s worker and dispatch tools."
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (destination == "Capabilities") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Accept new jobs", Modifier.weight(1f))
                Switch(checked = remember(revision) { ledger.accepting() }, onCheckedChange = { value -> work { withContext(Dispatchers.IO) { com.jarves.mh.capabilities.capability(context,"worker.acceptJobs",JSONObject().put("enabled",value)) }; if (value) "Accepting jobs when worker is started" else "New claims paused; active job continues" } })
            }
            if (destination == "Agent Activity") com.jarves.mh.ui.WorkbenchActions {
                listOf("Agent Activity", "Task Checkpoints", "Artifact Vault").forEach { name ->
                    FilterChip(selected = tab == name, onClick = { tab = name; shown = 50 }, label = { Text(when(name) { "Agent Activity" -> "Feed"; "Task Checkpoints" -> "Checkpoints"; else -> "Vault" }) })
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message.takeLast(10000), style = MaterialTheme.typography.bodySmall)
            when (tab) {
                "Capabilities" -> {
                    Text(PocketforgeWorkerService.discovery(model, ledger.accepting()).toString(2), style = MaterialTheme.typography.bodySmall)
                    Text("Dispatch uses the connected server's forge_project tool and its existing worker leases. Load its current schema before submitting full arguments (including worker ID).")
                    OutlinedButton(enabled = !busy, onClick = { work {
                        val tool = withContext(Dispatchers.IO) { PocketforgeSettings(context).client().listTools().firstOrNull { it.name == "forge_project" } }
                            ?: error("This server does not expose forge_project")
                        schema = tool.schema?.toString(2) ?: "No input schema returned"
                        "Loaded forge_project schema"
                    } }) { Text("Load dispatch schema") }
                    if (schema.isNotEmpty()) Text(schema, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = dispatch, onValueChange = { dispatch = it }, label = { Text("forge_project JSON arguments") }, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !busy && running && ledger.accepting() && schema.isNotEmpty(), onClick = { work {
                        val args = JSONObject(dispatch)
                        withContext(Dispatchers.IO) { PocketforgeSettings(context).client().call("forge_project", args).pocketforgeText() }
                    } }) { Text("Dispatch to server") }
                }
                "Artifact Vault", "Task Checkpoints", "Agent Activity" -> {
                    if (tab == "Task Checkpoints") Text("Pause/resume applies to terminal, git and build jobs. File checkpoints cover worker writes/deletes/renames only; restoring overwrites later edits. Interrupted processes are not replayed automatically.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(search, { search = it }, label = { Text("Search") }, modifier = Modifier.fillMaxWidth())
                    FilterChip(selected = filters, onClick = { filters = !filters }, label = { Text("Project & agent filters") })
                    if (filters) {
                    OutlinedTextField(project, { project = it }, label = { Text("Project ID filter") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(agent, { agent = it }, label = { Text("Agent filter") }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(onClick = { oldest = !oldest }) { Text(if (oldest) "Sort: oldest first" else "Sort: newest first") }
                    val key = when (tab) { "Artifact Vault" -> "artifacts"; "Task Checkpoints" -> "tasks"; else -> "activity" }
                    val all = remember(revision, key) { ledger.rows(key) }
                    if (key == "artifacts") Text("${all.size} artifacts · ${usage.first} bytes stored · ${usage.second} bytes in rollback snapshots")
                    val rows = all.filter { it.toString().contains(search, true) && it.optString("agent").contains(agent, true) && it.optString("project").contains(project, true) }.let { if (oldest) it.reversed() else it }
                    if (rows.isEmpty()) com.jarves.mh.ui.HarnessEmptyState(
                        icon = androidx.compose.material.icons.Icons.Default.History,
                        explanation = "No entries match your filters yet.", action = "Clear filters",
                        onAction = { search = ""; project = ""; agent = "" },
                    )
                    rows.take(shown).forEach { row ->
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (key == "artifacts") row.optString("name") else "${row.optString("operation")} · ${row.optString("status")}")
                        Text("${row.optString("agent")} · ${row.optString("project")}\n${DateFormat.getDateTimeInstance().format(Date(row.optLong("time")))}", style = MaterialTheme.typography.bodySmall)
                        if (key == "artifacts") {
                            val id = row.getString("id")
                            Text("${row.optString("type")} · ${row.optLong("size")} bytes · ${row.optString("operation")}")
                            ArtifactPreview(ledger, id, row.optString("type"))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { work {
                                    val file = withContext(Dispatchers.IO) { ledger.artifact(id) }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                        type = mime(file); putExtra(Intent.EXTRA_STREAM, uri); clipData = ClipData.newRawUri("artifact", uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }, "Share artifact")); "Share sheet opened"
                                } }) { Text("Share") }
                                OutlinedButton(onClick = { work { download = withContext(Dispatchers.IO) { ledger.artifact(id) }; save.launch(row.getString("name")); "Choose a download destination" } }) { Text("Save") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { work {
                                    val file = withContext(Dispatchers.IO) { ledger.artifact(id) }
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(file)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); "Opened artifact"
                                } }) { Text("Open") }
                                OutlinedButton(onClick = { confirm = "Permanently delete ${row.optString("name")}?" to { work { if (snackbar.showSnackbar("Delete artifact?", actionLabel = "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) "Deletion cancelled" else { withContext(Dispatchers.IO) { ledger.deleteArtifact(id) }; "Artifact deleted" } } } }) { Text("Delete") }
                            }
                        } else {
                            Text("Updated: ${DateFormat.getDateTimeInstance().format(Date(row.optLong("updated", row.optLong("time"))))}", style = MaterialTheme.typography.bodySmall)
                            Text(row.optString("action"), style = MaterialTheme.typography.bodySmall)
                            Text(row.optString("output").takeLast(8192), style = MaterialTheme.typography.bodySmall)
                            if (key == "tasks") {
                                val taskKey = row.getString("key")
                                val active = running && currentTask == taskKey
                                if (active) {
                                    if (row.optString("operation") in setOf("terminal", "git", "build")) OutlinedButton(onClick = { work {
                                        withContext(Dispatchers.IO) { com.jarves.mh.capabilities.capability(context,if(row.optString("status") in setOf("paused", "pause requested")) "checkpoints.resume" else "checkpoints.pause",JSONObject().put("key",taskKey).put("projectId",row.getString("project"))) }; "Task control saved"
                                    } }) { Text(if (row.optString("status") in setOf("paused", "pause requested")) "Resume" else "Pause") }
                                    OutlinedButton(onClick = { work { withContext(Dispatchers.IO) { com.jarves.mh.capabilities.capability(context,"checkpoints.cancel",JSONObject().put("key",taskKey).put("projectId",row.getString("project"))) }; "Cancellation requested; waiting for native termination" } }) { Text("Cancel") }
                                }
                                if (row.has("snapshot") && !active) OutlinedButton(onClick = {
                                    confirm = "Restore the saved before-image? This overwrites later edits at: ${row.optJSONArray("snapshotPaths")?.let { paths -> (0 until paths.length()).joinToString { paths.getJSONObject(it).getString("path") } }}. Stop the worker first." to { work {
                                        com.jarves.mh.capabilities.capability(context,"checkpoints.restore",JSONObject().put("key",taskKey).put("projectId",row.getString("project"))); "File checkpoint restored"
                                    } }
                                }, enabled = !running && !busy) { Text("Restore file checkpoint") }
                                row.optJSONObject("result")?.let { Text(it.toString(2).takeLast(8192), style = MaterialTheme.typography.bodySmall) }
                                if (row.optString("status") == "interrupted") Text("Interrupted work is never replayed automatically. Restore a file checkpoint if available, then dispatch a new job from Capabilities.")
                            }
                        }
                        }
                        }
                    }
                    if (rows.size > shown) OutlinedButton(onClick = { shown += 50 }) { Text("Show more") }
                }
            }
        }
    }
    confirm?.let { (text, action) -> AlertDialog(onDismissRequest = { confirm = null }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { confirm = null; action() }) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }) }
}

private fun mime(file: File) = when (file.extension.lowercase()) {
    "apk" -> "application/vnd.android.package-archive"
    "json" -> "application/json"
    else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
}

@Composable
private fun ArtifactPreview(ledger: DeviceLedger, id: String, type: String) {
    val preview by produceState<Pair<android.graphics.Bitmap?, String>>(null to "", id) {
        value = withContext(Dispatchers.IO) { runCatching {
            val file = ledger.artifact(id)
            if (type in setOf("png", "jpg", "jpeg", "webp")) {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(file.path, bounds)
                val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 320).coerceAtLeast(1) }
                android.graphics.BitmapFactory.decodeFile(file.path, options) to ""
            } else if (type in setOf("txt", "json", "md", "html", "kt", "js", "ts", "css", "log", "xml")) {
                null to file.reader().use { reader -> val chars = CharArray(2000); val n = reader.read(chars); if (n > 0) String(chars, 0, n) else "" }
            } else null to ""
        }.getOrElse { null to (it.message ?: "Preview unavailable") } }
    }
    preview.first?.let { Image(it.asImageBitmap(), contentDescription = "Artifact thumbnail", modifier = Modifier.size(160.dp)) }
    if (preview.second.isNotEmpty()) Text(preview.second, style = MaterialTheme.typography.bodySmall)
}
