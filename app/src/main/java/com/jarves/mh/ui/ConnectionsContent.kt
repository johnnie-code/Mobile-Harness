package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Hub
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jarves.mh.connections.*
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable fun ConnectionsContent(automationOnly: Boolean = false, snackbarHostState: SnackbarHostState? = null) {
    val context = LocalContext.current
    val store = remember { ConnectionStore(File(context.filesDir, "connections.json")) }
    val records = remember { WorkspaceRecords.at(context.filesDir) }
    var agentMessage by remember { mutableStateOf("") }
    val vault = remember { ApiKeyVault(context) }
    var section by remember { mutableStateOf(if (automationOnly) "Skills / agents" else "Connections") }
    var expandedId by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val loaded = remember(revision) { runCatching { store.list() } }
    val rows = loaded.getOrDefault(emptyList())
    var editing by remember { mutableStateOf<Connection?>(null) }
    var message by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    val routingPrefs = remember { context.getSharedPreferences("model-routing",0) }
    var goal by remember { mutableStateOf(routingPrefs.getString("goal","balanced")!!) }
    var channelMessage by remember { mutableStateOf("") }
    var tool by remember { mutableStateOf("") }
    var arguments by remember { mutableStateOf("{}") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = snackbarHostState ?: remember { SnackbarHostState() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val apiState by LocalApiService.state.collectAsState()
    fun run(block: suspend () -> String) { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); busy=true; scope.launch {
        try { message=withContext(Dispatchers.IO) { runCatching { block() }.getOrElse { if(it is IntegrationFailure) it.message.orEmpty() else "Operation failed (${it.javaClass.simpleName}); check endpoint and credentials." } } }
        finally { busy=false; revision++ }
        scope.launch { snackbar.showSnackbar(message.take(180)) }
    } }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(if (automationOnly) "Automation" else "Connections", style=MaterialTheme.typography.titleLarge)
        Text(if (automationOnly) "Tools and routines for your workspace." else "Manage providers, services and your phone worker.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val sections = if (automationOnly) listOf("Skills / agents", "Memory", "Scheduled jobs", "Browser", "Search") else listOf("Connections", "Marketplace", "Router / API", "PocketForge")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sections.forEach { name ->
                FilterChip(selected = section == name, enabled = !busy, onClick = { section = name }, label = { Text(name) })
            }
        }
        if (!automationOnly && section == "Connections") AgentToolsContent()

        if (section == "PocketForge") PocketForgeSettingsContent()
        if(loaded.isFailure) Text("Connection metadata could not be read. Do not overwrite it; restore app data or inspect connections.json.")
        if(section=="Marketplace") {
        Text("Integration marketplace: built-in adapters. Add installs a configured adapter into Connections. External executable plugins and channel inbound subscriptions are not supported.")
        ConnectionCatalog.templates.forEach { c ->
            Card(onClick = { if (!busy) editing = c.copy(id=java.util.UUID.randomUUID().toString()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Hub, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                        Text(c.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Add", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        }
        if(section=="Router / API") {
        Text("Phone provider API: $apiState")
        Text("Loopback only; model phone-router. Text responses only; no streaming/tools. API stops when explicitly stopped or the OS terminates the service.")
        Row {
            TextButton(onClick={runCatching {
                if(!vault.contains("local-api:token")) vault.put("local-api:token",java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString())
                androidx.core.content.ContextCompat.startForegroundService(context,android.content.Intent(context,LocalApiService::class.java))
            }.onFailure { message="Service start failed; check notification permission" }}) { Text("Start API") }
            TextButton(onClick={context.stopService(android.content.Intent(context,LocalApiService::class.java))}) { Text("Stop API") }
            TextButton(onClick={
                val key=vault.get("local-api:token")
                if(key==null) message="Start API to generate a key" else {
                    (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Phone provider","Base URL: http://127.0.0.1:8765/v1\nKey: $key"))
                    message="Base URL and key copied to system clipboard"
                }
            }) { Text("Copy URL + key") }
        }
        Text("Model router: preferences use model-name heuristics, not live price/capability data. Failed providers fall back in ranked order.")
        Row { listOf("balanced","speed","cost","complexity").forEach { g -> TextButton(onClick={goal=g; routingPrefs.edit().putString("goal",g).apply()}) { Text(if(goal==g) "[$g]" else g) } } }
        OutlinedTextField(prompt,{prompt=it},label={Text("Task for model router")})
        TextButton(enabled=!busy && prompt.isNotBlank(),onClick={run {
            val result=RoutedGateway(store,ProviderGateway(IntegrationClient(vault))).complete(prompt,RoutingPreference(goal))
            result.second+"\n\n"+result.first
        }}) { Text("Run with fallback") }
        }
        TextButton(enabled=!busy,onClick={revision++}) {Text("Refresh connection state") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message.take(12000))
        when(section) {
            "Skills / agents" -> AutomationContent()
            "Memory" -> MemoryContent()
            "Scheduled jobs" -> JobsContent()
            "Browser" -> BrowserContent()
            "Search" -> SearchContent()
        }
        if(section=="Connections" && rows.isEmpty()) HarnessEmptyState(Icons.Default.Hub,
            "Connect a service to get started.", "Browse marketplace", { section = "Marketplace" })
        if(section=="Connections") rows.forEach { c -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
            TextButton(onClick={expandedId=if(expandedId==c.id) "" else c.id}) {Text(c.name, style=MaterialTheme.typography.titleSmall)}
            Text("${c.kind} · ${c.endpoint}\nScopes: ${c.scopes.ifBlank { "Provider-defined; verify token permissions" }}\n${c.status}")
            Row { Switch(c.enabled, enabled=!busy, onCheckedChange={ run { store.save(c.copy(enabled=it)); "Connection updated" } }); TextButton(enabled=!busy,onClick={editing=c}) { Text("Configure / reconnect") } }
            if(expandedId==c.id) {
            Text("Connection ID for skill recipes: ${c.id}")
            if(c.kind in setOf("telegram","slack","discord","whatsapp")) {
                Text("Outbound messages only. Test sends a real connection-test message. Slack/Discord: paste full incoming webhook URL into encrypted token field. Telegram: resource = chat ID. WhatsApp: resource = phone-id:recipient; business messaging window/template restrictions apply. No inbound subscriptions or automatic job notifications in this build.")
                OutlinedTextField(channelMessage,{channelMessage=it},label={Text("Message to channel")})
                TextButton(enabled=!busy && c.enabled && channelMessage.isNotBlank(),onClick={run {com.jarves.mh.capabilities.capability(context,"channels.send",org.json.JSONObject().put("connectionId",c.id).put("text",channelMessage)).toString()}}) {Text("Send channel message")}
            }
            if(c.kind=="device") DeviceBridgeContent(c,IntegrationClient(vault),busy,::run)
            if(c.kind in setOf("vercel","render","supabase","cloud")) CloudConnectionContent(c,IntegrationClient(vault),busy,::run)
            if(c.kind in setOf("github","gitlab","bitbucket")) GitConnectionContent(c,IntegrationClient(vault),busy,::run)
            if(c.kind=="webhook") {
                Text("POST http://127.0.0.1:8765/hooks/${c.id} with Authorization: Bearer <saved token>. Start Phone API above. Model/resource field is the workflow prompt. Loopback only; retries are manual. Workflow is a routed model task, not a shell command.")
                records.rows("deliveries").filter { it.optString("connection")==c.id }.takeLast(10).forEach { delivery ->
                    Text("${delivery.optLong("time")}: ${delivery.optString("status")}")
                    if(delivery.optString("status")=="failed") TextButton(enabled=!busy,onClick={run {
                        WebhookRouter.execute(c,delivery.optString("payload"),records,RoutedGateway(store,ProviderGateway(IntegrationClient(vault)))); "Retried delivery"
                    }}) { Text("Retry failed delivery") }
                }
            }
            if(c.kind=="agent") {
                Text("OpenAI-compatible agent endpoints only. Vendor-specific Claude/OpenClaw/Hermes/Comma protocols require an adapter; unsolicited inbound messages are not supported.")
                records.rows("messages").filter { it.optString("connection")==c.id }.takeLast(10).forEach { Text(it.optString("prompt")+"\n"+it.optString("reply")) }
                OutlinedTextField(agentMessage,{agentMessage=it},label={Text("Message to agent")})
                TextButton(enabled=!busy && c.enabled && agentMessage.isNotBlank(),onClick={val sent=agentMessage; run {
                    val reply=ProviderGateway(IntegrationClient(vault)).complete(c,org.json.JSONArray().put(org.json.JSONObject().put("role","user").put("content",sent)))
                    records.put("messages",org.json.JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("connection",c.id).put("prompt",sent).put("reply",reply).put("time",System.currentTimeMillis()))
                    "Reply received and saved"
                }}) { Text("Send and receive") }
            }
            if(c.kind in setOf("openai","anthropic")) {
                TextButton(enabled=!busy && c.enabled,onClick={run { ProviderGateway(IntegrationClient(vault)).models(c).joinToString("\n").ifBlank { "Provider returned no model IDs; configure one manually." } }}) { Text("List models") }
            }
            if(c.kind=="mcp") {
                Text("Streamable MCP HTTP with JSON/SSE responses and session IDs. Command/stdio and legacy SSE GET transports are not supported in this build.")
                OutlinedTextField(tool,{tool=it},label={Text("Tool name")})
                OutlinedTextField(arguments,{arguments=it},label={Text("JSON arguments")})
                TextButton(enabled=!busy && c.enabled && tool.isNotBlank(),onClick={run {
                    McpClient(IntegrationClient(vault)).tools(c)
                    McpClient(IntegrationClient(vault)).call(c,"tools/call",org.json.JSONObject().put("name",tool).put("arguments",org.json.JSONObject(arguments))).toString()
                }}) { Text("Call tool (may change remote data)") }
            }
            }
            Row {
                TextButton(enabled=!busy && c.enabled,onClick={run {
                    try { val result=com.jarves.mh.capabilities.capability(context,"connections.test",org.json.JSONObject().put("connectionId",c.id)).toString(); store.save(c.copy(status=result.take(1000))); result }
                    catch(e: Exception) {store.save(c.copy(status=if(e is IntegrationFailure) e.message.orEmpty() else "Test failed (${e.javaClass.simpleName}); check endpoint, resource and credentials")); throw e}
                }}) { Text("Test") }
                TextButton(enabled=!busy,onClick={scope.launch {
                    if (snackbar.showSnackbar("Disconnect ${c.name}?", actionLabel = "Undo", duration = SnackbarDuration.Short) != SnackbarResult.ActionPerformed)
                        run { vault.remove(c.credentialId); store.save(c.copy(enabled=false,status="Disconnected")); "Credential removed" }
                }}) { Text("Disconnect") }
                TextButton(enabled=!busy,onClick={scope.launch {
                    if (snackbar.showSnackbar("Remove ${c.name}?", actionLabel = "Undo", duration = SnackbarDuration.Short) != SnackbarResult.ActionPerformed)
                        run { vault.remove(c.credentialId); store.remove(c.id); "Removed" }
                }}) { Text("Remove") }
            }
        } } }
    }
    editing?.let { initial ->
        var name by remember(initial) { mutableStateOf(initial.name) }
        var endpoint by remember(initial) { mutableStateOf(initial.endpoint) }
        var model by remember(initial) { mutableStateOf(initial.model) }
        var scopes by remember(initial) { mutableStateOf(initial.scopes) }
        var secret by remember(initial) { mutableStateOf("") }
        var error by remember(initial) { mutableStateOf("") }
        AlertDialog(onDismissRequest={editing=null}, title={Text("Configure ${initial.kind}")}, text={Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(name,{name=it},label={Text("Name")})
            OutlinedTextField(endpoint,{endpoint=it},label={Text("HTTPS endpoint (loopback HTTP allowed)")})
            if(initial.kind in setOf("openai","anthropic","agent")) ConnectionModelChoice(model,true,true,{model=it},discover={
                com.jarves.mh.network.ConnectionProviderApiClient(context).discoverModels(endpoint,
                    secret.ifBlank {vault.get(initial.credentialId).orEmpty()},
                    if(initial.kind=="anthropic") com.jarves.mh.model.ProviderProtocol.ANTHROPIC else com.jarves.mh.model.ProviderProtocol.OPENAI_CHAT)
            }) else OutlinedTextField(model,{model=it},label={Text("Resource ID")})
            OutlinedTextField(scopes,{scopes=it},label={Text("Granted scopes (documentation)")})
            OutlinedTextField(secret,{secret=it},label={Text("Token; blank keeps saved credential")},visualTransformation=PasswordVisualTransformation())
            Text(error)
        }}, confirmButton={TextButton(onClick={
            runCatching {
                IntegrationClient.validateEndpoint(endpoint)
                require(name.isNotBlank())
                if(secret.isNotBlank()) vault.put(initial.credentialId,secret)
                store.save(initial.copy(name=name.trim(),endpoint=endpoint.trim().trimEnd('/'),model=model.trim(),scopes=scopes,status="Not tested"))
            }.onSuccess { editing=null; section="Connections"; expandedId=initial.id; revision++ }.onFailure { error="Enter a name and valid HTTPS endpoint without credentials or query parameters." }
        }) {Text("Save")}}, dismissButton={TextButton(onClick={editing=null}) {Text("Cancel")}})
    }
}
