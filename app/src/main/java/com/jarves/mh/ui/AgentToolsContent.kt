package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jarves.mh.capabilities.*
import com.jarves.mh.connections.LocalApiService
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable fun AgentToolsContent() {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("capability-tools",0) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enabled",false)) }
    var revision by remember { mutableIntStateOf(0) }
    val scope=rememberCoroutineScope()
    var testResult by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    var testing by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val state by LocalApiService.state.collectAsState()
    val count=remember { AppCapabilities.get(context.applicationContext as Application).tools().length() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("App tools",style=MaterialTheme.typography.titleMedium)
            Text("Loopback MCP · tools: $count")
            var showTools by remember {mutableStateOf(false)}
            TextButton(onClick={showTools=!showTools}) {Text(if(showTools) "Hide plugin tools" else "Tools this plugin adds")}
            if(showTools) {
                val tools=remember {AppCapabilities.get(context.applicationContext as Application).tools()}
                Column(Modifier.heightIn(max=280.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    for(i in 0 until tools.length()) {val tool=tools.getJSONObject(i);Text(tool.optString("name"),style=MaterialTheme.typography.labelMedium);Text(tool.optString("description"),style=MaterialTheme.typography.bodySmall)}
                }
            }

            Text("$state · http://127.0.0.1:8765/mcp",style=MaterialTheme.typography.bodySmall)
            Text("Off by default. Enabling grants selected agents access to app tools, including starting/stopping the shared Cloud PC, running commands, writing files, terminating owned processes and controlling its desktop. These runtimes currently auto-approve tools; this switch grants that authority. The listener shares the Router/API service and stops when Android ends it. Start again here after a restart.",style=MaterialTheme.typography.bodySmall)
            fun start() {
                runCatching {
                    val vault=ApiKeyVault(context)
                    if(!vault.contains(AgentToolAccess.TOKEN)) vault.put(AgentToolAccess.TOKEN,java.util.UUID.randomUUID().toString()+java.util.UUID.randomUUID().toString())
                    androidx.core.content.ContextCompat.startForegroundService(context,Intent(context,LocalApiService::class.java))
                    prefs.edit().putBoolean("enabled",true).apply(); enabled=true;error=""
                }.onFailure { error="Could not start listener: ${it.javaClass.simpleName}" }
            }
            Row { Text("Enable app tools",Modifier.weight(1f)); Switch(enabled,{value -> if(value) start() else {prefs.edit().putBoolean("enabled",false).apply();enabled=false} }) }
            if(enabled) TextButton(onClick={start()}) {Text("Start / restart listener")}
            listOf("claude" to "Claude Code · native MCP (--mcp-config)","deepseek" to "DeepSeek · shell → MCP HTTP bridge","antigravity" to "Antigravity · shell → MCP HTTP bridge").plus(com.jarves.mh.runtime.PhoneAgents.all.map {it.id to "${it.name} · shell → MCP HTTP bridge"}).forEach { (key,label) ->
                val selected=remember(revision) { prefs.getBoolean(key,false) }
                Row { Column(Modifier.weight(1f)) { Text(label); Text("tools: ${if(enabled && selected) count else 0} · applies to next agent turn",style=MaterialTheme.typography.bodySmall)
                    Text(remember(revision) { prefs.getString("status:$key","Not injected yet; start an agent turn")!! },style=MaterialTheme.typography.bodySmall) }; Switch(selected,{prefs.edit().putBoolean(key,it).apply();revision++},enabled=enabled) }
            }
            listOf("claude","deepseek","antigravity").forEach { key ->
                TextButton(enabled=enabled && prefs.getBoolean(key,false) && testing.isBlank(),onClick={
                    testing=key
                    scope.launch {
                        val result=withContext(Dispatchers.IO) {
                            val started=android.os.SystemClock.elapsedRealtime()
                            runCatching {
                                val token=AgentToolAccess.scopedToken(ApiKeyVault(context).get(AgentToolAccess.TOKEN) ?: error("Token missing"),key)
                                val conn=java.net.URL("http://127.0.0.1:8765/mcp").openConnection() as java.net.HttpURLConnection
                                try {
                                    conn.requestMethod="POST";conn.connectTimeout=5000;conn.readTimeout=15000;conn.doOutput=true
                                    conn.setRequestProperty("Authorization","Bearer $token");conn.setRequestProperty("Content-Type","application/json")
                                    val body=JSONObject().put("jsonrpc","2.0").put("id",1).put("method","tools/call").put("params",JSONObject().put("name","nex.notes.list").put("arguments",JSONObject())).toString().toByteArray()
                                    conn.setFixedLengthStreamingMode(body.size);conn.outputStream.use { it.write(body) }
                                    val code=conn.responseCode
                                    val bytes=(if(code==200) conn.inputStream else conn.errorStream).use { it.readBytes() }
                                    val payload=String(bytes,Charsets.UTF_8)
                                    val rpc=JSONObject(payload)
                                    val ok=code==200 && rpc.optJSONObject("result")?.optBoolean("isError",true)==false
                                    "${if(ok) "PASS" else "FAIL"} · HTTP $code · ${android.os.SystemClock.elapsedRealtime()-started} ms · ${bytes.size} bytes\n$payload"
                                } finally { conn.disconnect() }
                            }.getOrElse { "FAIL · ${android.os.SystemClock.elapsedRealtime()-started} ms · ${it.javaClass.simpleName}: ${it.message}" }
                        }
                        testResult=testResult+(key to result);testing="";revision++
                    }
                }) { Text(if(testing==key) "Testing $key…" else "Test $key tools (HTTP round-trip)") }
                testResult[key]?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
            }
            Text("Tests call the real endpoint and report response bytes and latency. They do not prove a harness CLI consumed its injected configuration.",style=MaterialTheme.typography.bodySmall)
            Text("PocketForge uses capability.list / capability.invoke through the authenticated phone worker. Its access follows worker start/stop and Accept new jobs, independently of this listener.",style=MaterialTheme.typography.bodySmall)
            Text("DeepSeek and Antigravity receive mh tools / mh call on PATH, a stable instruction block and an ephemeral token environment variable for their existing shell tool.",style=MaterialTheme.typography.bodySmall)
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}
