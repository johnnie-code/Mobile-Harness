package com.jarves.mh.cloudpc

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable fun CatalogHarnesses(model: HarnessSessions=viewModel()) {
    var selected by remember { mutableStateOf<HarnessAgent?>(null) }
    val proved by model.proved.collectAsState(); val attached by model.attached.collectAsState(); val installed by model.installed.collectAsState()
    com.jarves.mh.ui.WorkbenchHeading("Agent catalog", "Choose how you work.", "Coding sessions and tools connected through your Cloud PC.")
    Text("Sessions stream here. Agents execute on the Cloud PC; tools execute through this phone’s shared registry. Server proof and machine installation are checked separately. No phone-to-server run has been confirmed.")
    model.agents.forEach { agent ->
        val access=harnessAccess(agent,proved,attached,agent.id in installed)
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
            Text(agent.name,style=MaterialTheme.typography.titleMedium)
            Text("In-app: ${access.inApp}\nTools: ${access.tools}\nExecutes: ${access.execution}\nOne-time setup: ${access.login}")
            Button(onClick={selected=agent}) { Text("${agent.name} session") }
        } }
    }
    selected?.let { agent -> Dialog(onDismissRequest={selected=null},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(onClick={selected=null}) { Text("Back to catalog (session retained)") }
            HarnessSessionScreen(agent,model)
        } }
    } }
}

@Composable fun HarnessSessionScreen(agent: HarnessAgent, model: HarnessSessions) {
    val status by model.status.collectAsState(); val attached by model.attached.collectAsState()
    val installed by model.installed.collectAsState(); val events by model.events.collectAsState(); val sessions by model.sessions.collectAsState()
    var channel by remember { mutableStateOf(model.defaultChannel) }; var proof by remember { mutableStateOf(false) }
    var prompt by remember(agent.id) { mutableStateOf("") }; var choice by remember(agent.id) { mutableStateOf("") }
    var project by remember(agent.id) { mutableStateOf("") }; var cwd by remember(agent.id) { mutableStateOf("/data/workspace") }
    var session by remember(agent.id,sessions) { mutableStateOf(model.saved(agent.id)) }
    com.jarves.mh.ui.WorkbenchHeading("Cloud PC session", agent.name, "Configure the connection, then start or resume your work.")
    Text(status)
    if(!agent.verified) Text("Unverified identity/install: session setup and history are available; starting this agent is disabled.")
    OutlinedTextField(channel,{channel=it},label={Text("Cloud PC session UUID")},modifier=Modifier.fillMaxWidth())
    Row { Checkbox(proof,{proof=it}); Text("Proof connection: allow unproved server to access the full app registry") }
    com.jarves.mh.ui.WorkbenchActions { Button(onClick={ runCatching { model.connect(channel,proof) }.onFailure { model.status.value=it.message.orEmpty() } }) { Text("Connect tools bridge") }; TextButton(onClick={model.disconnect()}) { Text("Disconnect") } }
    Text("Keep this screen/app active while tools run. Background suspension disconnects the bridge. A connection exposes real read, write and dangerous tools to this authorized machine.")
    OutlinedTextField(choice,{choice=it},label={Text("Model ID (blank = agent default)")},modifier=Modifier.fillMaxWidth())
    Text("NEX project: ${model.projects.firstOrNull { it.getString("id")==project }?.optString("title") ?: "None"}")
    TextButton(onClick={project=""}) { Text("No project") }
    model.projects.forEach { row -> TextButton(onClick={project=row.getString("id")}) { Text(row.getString("title")) } }
    OutlinedTextField(cwd,{cwd=it},label={Text("Cloud PC working directory")},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(prompt,{prompt=it},label={Text("Prompt")},modifier=Modifier.fillMaxWidth())
    com.jarves.mh.ui.WorkbenchActions {
        Button(enabled=agent.verified && attached && agent.id in installed && prompt.isNotBlank(),onClick={model.start(agent.id,prompt,choice,project,cwd,"")}) { Text("Start") }
        TextButton(enabled=agent.verified && attached && session.isNotBlank(),onClick={model.start(agent.id,prompt,choice,project,cwd,session)}) { Text("Resume") }
        TextButton(enabled=attached && session.isNotBlank(),onClick={model.stop(session)}) { Text("Stop") }
    }
    Text("History",style=MaterialTheme.typography.titleMedium)
    TextButton(enabled=attached,onClick={model.listSessions()}) { Text("Refresh machine sessions") }
    sessions.filter { it.optString("agent_id")==agent.id }.forEach { row -> TextButton(onClick={session=row.getString("session_id")}) { Text(row.getString("session_id")) } }
    TextButton(enabled=attached && session.isNotBlank(),onClick={model.history(session)}) { Text("Load machine history") }
    events.filter { it.optString("session_id")==session }.sortedBy { it.optLong("seq") }.forEach { row -> Text("${row.optLong("seq")} · ${row.optString("kind")} ${row.optString("text")}${row.opt("tool")?.let { "\n$it" } ?: ""}${row.opt("data")?.let { "\n$it" } ?: ""}") }
    if(!attached || agent.id !in installed) Text("Start is unavailable until the machine is attached and mh/health reports this agent installed. Use Cloud PC CLI agents for installation and one-time login; no login or tool compatibility is assumed.")
}
