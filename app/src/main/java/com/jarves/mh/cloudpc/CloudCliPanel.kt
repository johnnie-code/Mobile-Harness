package com.jarves.mh.cloudpc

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
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(entry.name,style=MaterialTheme.typography.titleMedium)
        Text("${entry.state} · ${entry.data.getString("vendor")} · ${entry.data.getString("login").replace('_',' ')}")
        Text(entry.reason,style=MaterialTheme.typography.bodySmall)
        Text(if(entry.state=="available") "Not connected: installation and account must be checked on your Cloud PC" else "No install or launch is offered until this identity is verified",style=MaterialTheme.typography.bodySmall)
        Button(enabled=entry.state=="available",onClick=open) { Text("Open ${entry.name} on Cloud PC") }
    } }
}

/** Catalog entry points reuse the existing Cloud PC surface, never a second navigation graph. */
@Composable fun CloudCliEntries() {
    val context=LocalContext.current
    val entries=remember {CloudCliCatalog.load(context)}
    var selected by remember {mutableStateOf<CloudCliEntry?>(null)}
    entries.forEach {entry -> CloudCliEntryCard(entry) {selected=entry} }
    selected?.let {entry -> Dialog(onDismissRequest={selected=null},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { Column {
            TextButton(onClick={selected=null}) {Text("Back to app")}
            CloudPcScreen(initialTab="CLI agents",initialCli=entry.id)
        } }
    } }
}

@Composable fun CloudCliPanel(model: CloudPcModel = viewModel(), initialCli: String="freebuff") {
    val context=LocalContext.current
    val entries=remember {CloudCliCatalog.load(context)}
    var selected by remember(initialCli) {mutableStateOf(initialCli)}
    val entry=entries.first {it.id==selected}
    var message by remember(selected) {mutableStateOf("Not connected: check Cloud PC and CLI installation")}
    var busy by remember {mutableStateOf(false)}
    val agent=remember(model,selected) {CloudCliAgent(model.api,entry)}
    fun run(block: suspend ()->Unit) {busy=true;model.run {try {block()} finally {busy=false}}}
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        entries.forEach {e -> FilterChip(e.id==selected,{if(!busy) selected=e.id},label={Text(e.name)},enabled=!busy)}
    }
    Text("${entry.name} · Cloud PC terminal agent",style=MaterialTheme.typography.titleMedium)
    Text("${entry.state} · ${entry.data.getString("login").replace('_',' ')}")
    Text(entry.reason)
    Text(message)
    if(entry.state=="available") {
        Text("The actual ${if(entry.desktop) "full-screen TUI opens in a Linux terminal window through the live desktop" else "CLI opens in the persistent terminal"}. Login, model selection and approval prompts belong to the CLI. This is not a chat-style harness. Credentials stay in its persistent machine HOME, never on this phone.")
        Row {
            TextButton(enabled=!busy,onClick={run {message=agent.inspect().getString("state")}}) {Text("Check installation")}
            TextButton(enabled=!busy,onClick={run {message=agent.install().getString("state")}}) {Text("Install ${entry.name}")}
        }
        Row {
            if(entry.data.getString("login")!="none") Button(enabled=!busy,onClick={run {
                if(entry.desktop) {agent.launch(true);model.openDesktop()} else model.openCliTerminal(agent,true)
                message="Login opened; follow the real CLI instructions on the machine"
            }}) {Text("Login / configure")}
            TextButton(enabled=!busy,onClick={run {
                if(entry.desktop) {agent.launch(false);model.openDesktop()} else model.openCliTerminal(agent,false)
                message="Session opened; account state is shown by the CLI"
            }}) {Text("Open session")}
        }
        if(!entry.desktop) { val state by model.state.collectAsState();TerminalPanel(model,state) }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Requires a ready machine with Python 3, tmux and, for desktop TUIs, xterm. Installations, replay journal and private HOME live under /data/workspace/.mobile-harness/agents/${entry.id}. Launch replays provisioning after restart. Exit detaches; tmux keeps the agent. Ctrl-C inside that terminal stops it.",style=MaterialTheme.typography.bodySmall)
        Text("These remote CLIs use their own tools and permissions on the Cloud PC. The phone’s loopback MCP provider is not forwarded into the machine. Claude, Antigravity and DeepSeek receive the shared Cloud PC provider through their existing phone tool transports.",style=MaterialTheme.typography.bodySmall)
    }
    Text("Verified ${entry.data.optString("verified_at")}; sources:",style=MaterialTheme.typography.labelMedium)
    val sources=entry.data.getJSONArray("sources")
    for(i in 0 until sources.length()) Text(sources.getString(i),style=MaterialTheme.typography.bodySmall)
}
