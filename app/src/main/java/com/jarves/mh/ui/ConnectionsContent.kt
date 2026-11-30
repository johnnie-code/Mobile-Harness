package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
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

@Composable fun ConnectionsContent() {
    val context = LocalContext.current
    val store = remember { ConnectionStore(File(context.filesDir, "connections.json")) }
    val records = remember { WorkspaceRecords.at(context.filesDir) }
    var agentMessage by remember { mutableStateOf("") }
    val vault = remember { ApiKeyVault(context) }
    var revision by remember { mutableIntStateOf(0) }
    val rows = remember(revision) { runCatching { store.list() }.getOrDefault(emptyList()) }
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
    val apiState by LocalApiService.state.collectAsState()
    fun run(block: suspend () -> String) { busy=true; scope.launch {
        try { message=withContext(Dispatchers.IO) { runCatching { block() }.getOrElse { "Operation failed (${it.javaClass.simpleName}); check endpoint and credentials." } } }
        finally { busy=false; revision++ }
    } }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Connections", style=MaterialTheme.typography.titleMedium)
        Text("Credentials use Android Keystore. Tests send real requests and may incur provider charges. Secrets are excluded from integration exports.")
        Text("Integration marketplace: built-in adapters. Add installs a configured adapter into Connections. External executable plugins and channel inbound subscriptions are not supported.")
        ConnectionCatalog.templates.chunked(2).forEach { pair -> Row { pair.forEach { c ->
            TextButton(enabled=!busy, onClick={ editing=c.copy(id=java.util.UUID.randomUUID().toString()) }, modifier=Modifier.weight(1f)) { Text("Add ${c.name}") }
        } } }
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
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message.take(12000))
        AutomationContent()
        MemoryContent()
        JobsContent()
        BrowserContent()
        SearchContent()
        rows.forEach { c -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
            Text(c.name, style=MaterialTheme.typography.titleSmall)
            Text("${c.kind} · ${c.endpoint}\nScopes: ${c.scopes.ifBlank { "Provider-defined; verify token permissions" }}\n${c.status}")
            Row { Switch(c.enabled, enabled=!busy, onCheckedChange={ run { store.save(c.copy(enabled=it)); "Connection updated" } }); TextButton(enabled=!busy,onClick={editing=c}) { Text("Configure / reconnect") } }
            if(c.kind in setOf("telegram","slack","discord","whatsapp")) {
                Text("Outbound messages only. Test sends a real connection-test message. Slack/Discord: paste full incoming webhook URL into encrypted token field. Telegram: resource = chat ID. WhatsApp: resource = phone-id:recipient; business messaging window/template restrictions apply. No inbound subscriptions or automatic job notifications in this build.")
                OutlinedTextField(channelMessage,{channelMessage=it},label={Text("Message to channel")})
                TextButton(enabled=!busy && c.enabled && channelMessage.isNotBlank(),onClick={run {ChannelGateway.send(c,vault,channelMessage)}}) {Text("Send channel message")}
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
                Text("Stateless MCP HTTP only. SSE, stdio and session-ID servers are not supported in this build.")
                OutlinedTextField(tool,{tool=it},label={Text("Tool name")})
                OutlinedTextField(arguments,{arguments=it},label={Text("JSON arguments")})
                TextButton(enabled=!busy && c.enabled && tool.isNotBlank(),onClick={run {
                    McpClient(IntegrationClient(vault)).tools(c)
                    McpClient(IntegrationClient(vault)).call(c,"tools/call",org.json.JSONObject().put("name",tool).put("arguments",org.json.JSONObject(arguments))).toString()
                }}) { Text("Call tool (may change remote data)") }
            }
            Row {
                TextButton(enabled=!busy && c.enabled,onClick={run {
                    val result=IntegrationClient(vault).test(c); store.save(c.copy(status=result)); result
                }}) { Text("Test") }
                TextButton(enabled=!busy,onClick={run { vault.remove(c.credentialId); store.save(c.copy(enabled=false,status="Disconnected")); "Credential removed" }}) { Text("Disconnect") }
                TextButton(enabled=!busy,onClick={run { vault.remove(c.credentialId); store.remove(c.id); "Removed" }}) { Text("Remove") }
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
        AlertDialog(onDismissRequest={editing=null}, title={Text("Configure ${initial.kind}")}, text={Column {
            OutlinedTextField(name,{name=it},label={Text("Name")})
            OutlinedTextField(endpoint,{endpoint=it},label={Text("HTTPS endpoint (loopback HTTP allowed)")})
            OutlinedTextField(model,{model=it},label={Text("Model / resource ID")})
            OutlinedTextField(scopes,{scopes=it},label={Text("Granted scopes (documentation)")})
            OutlinedTextField(secret,{secret=it},label={Text("Token; blank keeps saved credential")},visualTransformation=PasswordVisualTransformation())
            Text(error)
        }}, confirmButton={TextButton(onClick={
            runCatching {
                IntegrationClient.validateEndpoint(endpoint)
                require(name.isNotBlank())
                if(secret.isNotBlank()) vault.put(initial.credentialId,secret)
                store.save(initial.copy(name=name.trim(),endpoint=endpoint.trim().trimEnd('/'),model=model.trim(),scopes=scopes,status="Not tested"))
            }.onSuccess { editing=null; revision++ }.onFailure { error="Enter a name and valid HTTPS endpoint without credentials or query parameters." }
        }) {Text("Save")}}, dismissButton={TextButton(onClick={editing=null}) {Text("Cancel")}})
    }
}
