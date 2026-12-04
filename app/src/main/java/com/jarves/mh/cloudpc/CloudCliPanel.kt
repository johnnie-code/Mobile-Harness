package com.jarves.mh.cloudpc

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.verticalScroll
import com.jarves.mh.ui.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable fun CloudCliEntryCard(entry: CloudCliEntry, open: ()->Unit) {
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(KageSpace.md),verticalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
        Text(entry.name,style=MaterialTheme.typography.titleMedium)
        Text("${entry.state} · ${entry.data.getString("vendor")} · ${entry.data.getString("login").replace('_',' ')}")
        Text(entry.reason,style=MaterialTheme.typography.bodySmall)
        Text(if(entry.state=="available") "Not connected: installation and account must be checked on your Cloud PC" else "No install or launch is offered until this identity is verified",style=MaterialTheme.typography.bodySmall)
        Button(enabled=entry.state=="available",onClick=open) { Text("Open ${entry.name} on Cloud PC") }
    } }
}

/** Catalog entry points reuse the existing Cloud PC surface, never a second navigation graph. */
@Composable fun CloudCliEntries() {
    CatalogHarnesses()
}

@Composable fun CloudCliPanel(model: CloudPcModel = viewModel(), initialCli: String="freebuff") {
    val context=LocalContext.current
    val entries=remember {CloudCliCatalog.load(context)}
    var selected by remember(initialCli) {mutableStateOf(initialCli)}
    val entry=entries.first {it.id==selected}
    val pcState by model.state.collectAsState()
    val operation=pcState.cliOperations[selected] ?: CliOperation()
    val busy=pcState.cliOperations.values.any {it.busy}
    var diagnostics by remember(selected) {mutableStateOf(false)}
    val agent=remember(model,selected) {CloudCliAgent(model.api,entry,ownerInstructions={com.jarves.mh.instructions.AgentContextStore(context).managedBlock(entry.id)})}
    fun run(block: suspend ((String)->Unit)->Unit) = model.runCli(selected,block)
    fun openAgent() = run { stage ->
        agent.prepare(stage)
        stage("Opening ${entry.name} terminal…")
        if(entry.desktop) {agent.launch(false);model.openDesktop()} else model.openCliTerminal(agent,false)
        stage("Terminal requested. Account and permissions are shown by the CLI.")
    }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
        entries.forEach {e -> FilterChip(e.id==selected,{if(!busy) selected=e.id},label={Text(e.name)},enabled=!busy)}
    }
    WorkbenchHeading("Cloud PC agent", entry.name, "Install, connect and run this agent in its persistent machine terminal.")
    Text("${entry.state} · ${entry.data.getString("login").replace('_',' ')}")
    Text(entry.reason)
    if(operation.message.isNotBlank() && !operation.busy) Text(operation.message,style=MaterialTheme.typography.bodyMedium,
        color=if(operation.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    if(operation.failed) {
        TextButton(enabled=!busy,onClick={openAgent()},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Try again")}
        TextButton(onClick={diagnostics=true},modifier=Modifier.heightIn(min=KageSize.control)) {Text("View install log")}
    }
    if(diagnostics) AlertDialog(onDismissRequest={diagnostics=false},title={Text("Install log")},
        text={Text(operation.diagnostic.ifBlank {"No install log yet"},modifier=Modifier.heightIn(max=320.dp).verticalScroll(rememberScrollState()))},
        confirmButton={TextButton(onClick={diagnostics=false}) {Text("Close")}})
    if(entry.state=="available") {
        if(entry.instructionFiles.isNotEmpty()) Text("Owner instructions and enabled global skills are synchronized before each Open to this agent’s private HOME. An already running terminal session may cache instructions: start a new session in the CLI to load changes. The app cannot intercept each terminal turn.",style=MaterialTheme.typography.bodySmall)
        Text("The actual ${if(entry.desktop) "full-screen TUI opens in a Linux terminal window through the live desktop" else "CLI opens in the persistent terminal"}. Login, model selection and approval prompts belong to the CLI. This is not a chat-style harness. Credentials stay in its persistent machine HOME, never on this phone.")
        Button(enabled=!busy,onClick={openAgent()},modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control)) {Text("Open ${entry.name}")}
        Text("Checks installation and installs if needed. Sign-in and consent stay in the real terminal.",style=MaterialTheme.typography.bodySmall)
        // Explicit controls remain available alongside the one-tap path.
        Column {
            TextButton(enabled=!busy,onClick={run { stage -> stage(agent.inspect().getString("state")) }},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Check installation")}
            TextButton(enabled=!busy,onClick={run { stage -> stage("Installing ${entry.name}…");stage(agent.install().getString("state")) }},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Install ${entry.name}")}
            if(entry.data.getString("login")!="none") OutlinedButton(enabled=!busy,onClick={run { stage ->
                agent.prepare(stage)
                stage("Opening sign-in…")
                if(entry.desktop) {agent.launch(true);model.openDesktop()} else model.openCliTerminal(agent,true)
                stage("Sign-in requested. Follow the real terminal instructions.")
            }},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Login / configure")}
            TextButton(enabled=!busy,onClick={run { stage ->
                stage("Opening session…")
                if(entry.desktop) {agent.launch(false);model.openDesktop()} else model.openCliTerminal(agent,false)
                stage("Session requested. Account state is shown by the CLI.")
            }},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open session")}
        }
        if(!entry.desktop) { val state by model.state.collectAsState();TerminalPanel(model,state) }
        if(operation.busy) OperationProgress(operation.message)
        Text("Requires a ready machine with Python 3, tmux and, for desktop TUIs, xterm. Installations, replay journal and private HOME live under /data/workspace/.mobile-harness/agents/${entry.id}. Launch replays provisioning after restart. Exit detaches; tmux keeps the agent. Ctrl-C inside that terminal stops it.",style=MaterialTheme.typography.bodySmall)
        Text("These remote CLIs use their own tools and permissions on the Cloud PC. The phone’s loopback MCP provider is not forwarded into the machine. Claude, Antigravity and DeepSeek receive the shared Cloud PC provider through their existing phone tool transports.",style=MaterialTheme.typography.bodySmall)
    }
    Text("Verified ${entry.data.optString("verified_at")}; sources:",style=MaterialTheme.typography.labelMedium)
    val sources=entry.data.getJSONArray("sources")
    for(i in 0 until sources.length()) Text(sources.getString(i),style=MaterialTheme.typography.bodySmall)
}
