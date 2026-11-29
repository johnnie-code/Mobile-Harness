package com.jarves.mh.pocketforge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** One Pocketforge working session, as `forge_session_list` reports it. */
data class PocketforgeSession(
    val id: String,
    val repo: String,
    val branch: String,
    val updatedAt: String,
)

/**
 * Pocketforge in the app: connect a token, list sessions, open one on a branch, run a command in
 * it, read a file, and open a pull request. Everything destructive (push, PR) is behind a tap that
 * names the branch and title first.
 */
@Composable
fun PocketForgeScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val workerStatus by PocketforgeWorkerService.workerStatus.collectAsState()
    val workerRunning by PocketforgeWorkerService.isRunning.collectAsState()
    val settings = remember { PocketforgeSettings(context) }
    val scope = rememberCoroutineScope()

    var endpoint by remember { mutableStateOf(settings.endpoint) }
    var tokenInput by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(settings.hasToken()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    var sessions by remember { mutableStateOf(emptyList<PocketforgeSession>()) }
    var selectedId by remember { mutableStateOf(settings.lastSessionId) }
    var repository by remember { mutableStateOf(settings.lastRepository) }
    var baseRef by remember { mutableStateOf("main") }
    var branch by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var filePath by remember { mutableStateOf("") }
    var fileBody by remember { mutableStateOf("") }
    var prTitle by remember { mutableStateOf("") }

    fun run(label: String, work: PocketforgeClient.() -> String) {
        if (busy) return
        busy = true
        status = label
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { settings.client().work() }
            }
            busy = false
            status = result.fold(onSuccess = { it }, onFailure = { it.message ?: "Failed" })
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Phone project worker", style = MaterialTheme.typography.titleMedium)
        Text("Uses the saved admin/unscoped PocketForge token. Jobs can change native projects and run commands on this phone.")
        Text(workerStatus)
        Button(onClick = {
            val intent = android.content.Intent(context, PocketforgeWorkerService::class.java)
            if (workerRunning) context.stopService(intent)
            else androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }, enabled = workerRunning || hasToken) {
            Text(if (workerRunning) "Stop phone worker" else "Start phone worker")
        }
        DeviceHub()
        Text("Pocketforge", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Remote coding sessions: the phone asks, a Pocketforge container runs the commands " +
                "and pushes the branch.",
            style = MaterialTheme.typography.bodyMedium,
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text("Endpoint") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text(if (hasToken) "Replace token" else "Bearer token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            settings.endpoint = endpoint
                            if (tokenInput.isNotBlank()) {
                                settings.saveToken(tokenInput)
                                tokenInput = ""
                                hasToken = true
                            }
                        },
                        enabled = !busy,
                    ) { Text("Save") }
                    OutlinedButton(
                        onClick = {
                            settings.endpoint = endpoint
                            run("Connecting…") {
                                val tools = listTools()
                                "Connected. " + tools.size + " tools: " +
                                    tools.take(8).joinToString(", ") { it.name }
                            }
                        },
                        enabled = !busy && hasToken,
                    ) { Text("Test connection") }
                }
            }
        }

        if (busy) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(status ?: "Working…", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        if (!hasToken) {
            Text(
                "Add a token above to list sessions.",
                style = MaterialTheme.typography.bodySmall,
            )
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sessions", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            run("Loading sessions…") {
                                val payload = payloadOf(listSessions())
                                sessions = parseSessions(payload)
                                if (sessions.isEmpty()) "No sessions yet." else "${sessions.size} sessions"
                            }
                        },
                        enabled = !busy,
                    ) { Text("Refresh") }
                }
                sessions.forEach { session ->
                    OutlinedButton(
                        onClick = {
                            selectedId = session.id
                            settings.lastSessionId = session.id
                            output = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                    ) {
                        Text(
                            session.id + "  " + session.branch + "  " + session.repo,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                    }
                }
                OutlinedTextField(
                    value = repository,
                    onValueChange = { repository = it },
                    label = { Text("New session repository (owner/name)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = baseRef,
                        onValueChange = { baseRef = it },
                        label = { Text("Base") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = branch,
                        onValueChange = { branch = it },
                        label = { Text("Branch") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = {
                        settings.lastRepository = repository
                        run("Opening session…") {
                            val payload = payloadOf(openSession(repository, baseRef, branch))
                            val id = payload.optString("sessionId")
                            if (id.isNotBlank()) {
                                selectedId = id
                                settings.lastSessionId = id
                            }
                            payload.toString(2)
                        }
                    },
                    enabled = !busy && repository.isNotBlank(),
                ) { Text("Open session") }
            }
        }

        val session = selectedId
        if (session.isNullOrBlank()) return@Column

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Session " + session, style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Shell command") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        val toRun = command.trim()
                        if (toRun.isEmpty()) return@Button
                        run("Running…") {
                            val payload = payloadOf(shell(session, toRun))
                            output = payload.optString("output").ifBlank { payload.toString(2) }
                            if (payload.optBoolean("timedOut")) output += "\n[timed out]"
                            output.takeLast(2_000)
                        }
                    },
                    enabled = !busy && command.isNotBlank(),
                ) { Text("Run") }
                if (output.isNotBlank()) {
                    Text(
                        output.takeLast(4_000),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        ),
                    )
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Files", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = filePath,
                    onValueChange = { filePath = it },
                    label = { Text("Path in the clone") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        run("Reading…") {
                            val payload = payloadOf(readFile(session, filePath))
                            fileBody = payload.optString("content", payload.toString(2))
                            fileBody.take(240).replace("\n", " ") + "…"
                        }
                    },
                    enabled = !busy && filePath.isNotBlank(),
                ) { Text("Read file") }
                if (fileBody.isNotBlank()) {
                    Text(
                        fileBody.take(4_000),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        ),
                    )
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pull request", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pushes the session branch and opens a PR. The title you type is the PR title.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = prTitle,
                    onValueChange = { prTitle = it },
                    label = { Text("PR title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        run("Opening pull request…") {
                            val payload = payloadOf(openPullRequest(session, prTitle))
                            payload.optString("url", payload.toString(2))
                        }
                    },
                    enabled = !busy && prTitle.isNotBlank(),
                ) { Text("Push & open PR") }
            }
        }
    }
}

/** MCP wraps tool output in `content[0].text`; decode it when it is JSON. */
private fun payloadOf(result: JSONObject): JSONObject {
    val text = result.pocketforgeText()
    return runCatching { JSONObject(text) }.getOrDefault(result)
}

private fun parseSessions(payload: JSONObject): List<PocketforgeSession> {
    val array = payload.optJSONArray("sessions") ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optString("id")
        if (id.isBlank()) return@mapNotNull null
        PocketforgeSession(
            id = id,
            repo = item.optString("repo"),
            branch = item.optString("branch"),
            updatedAt = item.optString("updatedAt"),
        )
    }
}
