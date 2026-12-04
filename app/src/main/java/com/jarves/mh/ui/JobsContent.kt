package com.jarves.mh.ui

import androidx.compose.foundation.layout.*

import androidx.compose.ui.Modifier

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import java.util.UUID
import com.jarves.mh.capabilities.capability
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable fun JobsContent() {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val nativeModel=remember { com.jarves.mh.pocketforge.PhoneProjectHost.get(context.applicationContext as android.app.Application) }
    val native by nativeModel.state.collectAsState()
    val records=remember { WorkspaceRecords.at(context.filesDir) }
    var operation by remember { mutableStateOf("provider") }
    var project by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var delay by remember { mutableStateOf("0") }
    var repeat by remember { mutableStateOf("0") }
    var revision by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Automation", "Put the next step on the calendar.", "Schedule a task and follow its execution history.")
    Text("Durable WorkManager provider tasks. Timing is approximate under Android battery restrictions. Recurrence minimum 15 minutes; 0 runs once. Native terminal/build operations use registered project IDs and serialize execution; stop the PocketForge worker first. Commands timeout after 5 minutes. Allow notifications in Android settings for completion alerts.")
    OutlinedTextField(operation,{operation=it},label={Text("Operation: provider, terminal or build")})
    native.projects.forEach { p -> TextButton(onClick={project=p.id}) {Text("Use ${p.name}: ${p.id}")} }
    OutlinedTextField(project,{project=it},label={Text("Registered project ID for terminal/build")})
    OutlinedTextField(prompt,{prompt=it},label={Text("Task prompt")})
    OutlinedTextField(delay,{delay=it},label={Text("Initial delay minutes")})
    OutlinedTextField(repeat,{repeat=it},label={Text("Repeat minutes; 0 = once")})
    TextButton(enabled=prompt.isNotBlank(),onClick={scope.launch { message=runCatching {
        val p=JSONObject().put("prompt",prompt).put("delayMinutes",delay.toLong()).put("repeatMinutes",repeat.toLong()).put("operation",operation)
        if(project.isNotBlank()) p.put("projectId",project)
        capability(context,"jobs.create",p); revision++; "Scheduled"
    }.getOrElse {it.message ?: "Invalid schedule"} }}) {Text("Schedule")}
    TextButton(onClick={revision++}) {Text("Refresh history")}
    remember(revision) { records.rows("jobs") }.takeLast(20).forEach { job ->
        Text("${job.optString("prompt")} · ${job.optString("status")}")
        TextButton(onClick={scope.launch { message=runCatching {capability(context,"jobs.cancel",JSONObject().put("id",job.getString("id"))); revision++; "Cancelled future work"}.getOrElse {it.message ?: "Cancel failed"} }}) {Text("Cancel job")}
    }
    remember(revision) { records.rows("job-history") }.takeLast(10).forEach { Text("${it.optLong("time")} · ${it.optString("status")}\n${it.optString("output").take(2000)}") }
    Text(message)
    }
}
