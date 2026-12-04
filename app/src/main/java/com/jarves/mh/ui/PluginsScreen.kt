package com.jarves.mh.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarves.mh.plugins.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun PluginsScreen(initialAgent: String,agents: List<Pair<String,String>>,back: ()->Unit) {
    val context=LocalContext.current
    val store=remember {McpPluginStore(context)}
    val scope=rememberCoroutineScope()
    var revision by remember {mutableIntStateOf(0)}
    var selected by remember {mutableStateOf("")}
    var agent by remember {mutableStateOf(initialAgent)}
    var input by remember {mutableStateOf("")}
    var name by remember {mutableStateOf("")}
    var adding by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    var confirmRemove by remember {mutableStateOf(false)}
    val plugins=remember(revision) {store.list()}
    val plugin=plugins.firstOrNull {it.id==selected}
    fun goBack() {when {adding -> {adding=false;input="";error=""};selected.isNotBlank() -> {selected="";error=""};else->back()}}
    fun startTransport() {
        val vault=com.jarves.mh.data.ApiKeyVault(context)
        if(!vault.contains(com.jarves.mh.capabilities.AgentToolAccess.TOKEN)) vault.put(com.jarves.mh.capabilities.AgentToolAccess.TOKEN,java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString())
        androidx.core.content.ContextCompat.startForegroundService(context,Intent(context,com.jarves.mh.connections.LocalApiService::class.java))
    }
    BackHandler(enabled=!busy) {goBack()}
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick={goBack()},enabled=!busy) {Text(if(selected.isBlank()&&!adding) "Back to Settings" else "Back to Plugins")}
        WorkbenchHeading("Agent workspace", if(adding) "Add MCP server" else plugin?.name ?: if(selected=="app-tools") "App tools" else "Plugins", "Connect tools with clear, per-agent permissions.")
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        when {
            adding -> {
                Text("Use a Streamable HTTP URL, or JSON with url and optional headers. You can also import an mcpServers object. Credentials in headers are encrypted on this device. Nothing is enabled until you grant agent and tool permissions.")
                OutlinedTextField(name,{name=it},label={Text("Name (optional)")},singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(input,{input=it},label={Text("URL or MCP JSON")},modifier=Modifier.fillMaxWidth().heightIn(min=180.dp))
                Text("Legacy SSE endpoints and stdio command installers are not supported by this Android transport. Use the server's Streamable HTTP endpoint.",style=MaterialTheme.typography.bodySmall)
                Button(enabled=!busy && input.isNotBlank(),onClick={
                    busy=true;error=""
                    scope.launch {
                        runCatching {withContext(Dispatchers.IO) {
                            val configs=McpPluginConfig.parse(input,name)
                            // Discover every server before writing any configuration.
                            val discovered=configs.map {it to HttpMcpClient(it.url,it.headers).tools()}
                            discovered.forEach {(config,tools)->store.add(config,tools)}
                        }}.onSuccess {revision++;adding=false;input="";name=""}.onFailure {error=it.message.orEmpty()}
                        busy=false
                    }
                }) {Text("Connect and import tools")}
            }
            selected=="app-tools" -> AgentToolsContent()
            plugin!=null -> {
                Text(plugin.url,style=MaterialTheme.typography.bodySmall)
                Text("This server receives the tool arguments and can act on connected resources. Review each tool before granting access. Agents receive a scoped bridge token; the server headers stay in the device vault.",style=MaterialTheme.typography.bodySmall)
                if(plugin.headerNames.isNotEmpty()) Text("Encrypted request headers: ${plugin.headerNames.joinToString()}",style=MaterialTheme.typography.bodySmall)
                var picker by remember {mutableStateOf(false)}
                Box {OutlinedButton(onClick={picker=true}) {Text(agents.firstOrNull {it.first==agent}?.second ?: agent)}
                    DropdownMenu(picker,{picker=false}) {agents.forEach {(id,label)->DropdownMenuItem(text={Text(label)},onClick={agent=id;picker=false})}}
                }
                val supported=McpPluginConfig.agent(agent) in com.jarves.mh.capabilities.AgentToolAccess.harnesses
                if(!supported) Text("This agent does not expose a separate authenticated plugin connection yet. Choose a supported phone agent.",style=MaterialTheme.typography.bodySmall)
                Row {Text("Enable for this agent",Modifier.weight(1f));Switch(remember(revision,agent) {store.enabled(agent,plugin)},{value->
                    runCatching {if(value)startTransport();store.enable(agent,plugin,value);revision++}.onFailure {error=it.message.orEmpty()}
                },enabled=supported)}
                Text("${plugin.tools.length()} tools · individual permissions default off",style=MaterialTheme.typography.titleSmall)
                for(i in 0 until plugin.tools.length()) {
                    val tool=plugin.tools.getJSONObject(i);val toolName=tool.getString("name")
                    SettingsSection(toolName,tool.optString("description","No description supplied by server")) {
                        Row {Text("Allow this tool",Modifier.weight(1f));Switch(store.allowed(agent,plugin,toolName),{store.allow(agent,plugin,toolName,it);revision++},enabled=store.enabled(agent,plugin))}
                        var schema by remember {mutableStateOf(false)}
                        TextButton(onClick={schema=!schema}) {Text(if(schema) "Hide input schema" else "Show input schema")}
                        if(schema) Text(tool.getJSONObject("inputSchema").toString(2),style=MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedButton(enabled=!busy,onClick={busy=true;scope.launch {runCatching {val tools=HttpMcpClient(plugin.url,store.headers(plugin)).tools();withContext(Dispatchers.IO) {store.refresh(plugin.id,tools)}}.onSuccess {revision++}.onFailure {error=it.message.orEmpty()};busy=false}}) {Text("Refresh server tools")}
                TextButton(onClick={confirmRemove=true},enabled=!busy) {Text("Remove plugin",color=MaterialTheme.colorScheme.error)}
            }
            else -> {
                Text("Reusable tool connections. Each agent and each external tool needs its own grant. Revoking a grant takes effect on the next call, including calls from an already running agent.",style=MaterialTheme.typography.bodySmall)
                KageListItem("App tools","Built-in MCP · app workspace and Cloud PC permissions",onClick={selected="app-tools"})
                plugins.forEach {row -> KageListItem(row.name,"${row.tools.length()} tools · ${row.url}",onClick={selected=row.id})}
                Button(onClick={adding=true;error=""},modifier=Modifier.fillMaxWidth()) {Text("Add MCP server by URL / JSON")}
                if(plugins.any {store.enabled(agent,it)}) TextButton(onClick={runCatching {startTransport()}.onFailure {error=it.message.orEmpty()}}) {Text("Restart plugin bridge")}
            }
        }
    }
    if(confirmRemove && plugin!=null) AlertDialog(onDismissRequest={confirmRemove=false},title={Text("Remove ${plugin.name}?")},text={Text("This revokes every agent's access and removes the saved server credentials.")},confirmButton={TextButton(onClick={store.remove(plugin.id);revision++;selected="";confirmRemove=false}) {Text("Remove")}},dismissButton={TextButton(onClick={confirmRemove=false}) {Text("Cancel")}})
}
