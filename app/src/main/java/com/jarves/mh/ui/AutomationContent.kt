package com.jarves.mh.ui

import androidx.compose.ui.Modifier

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.util.UUID

@Composable fun AutomationContent() {
    val context=LocalContext.current
    val records=remember { WorkspaceRecords.at(context.filesDir) }
    val store=remember { ConnectionStore(File(context.filesDir,"connections.json")) }
    val http=remember { IntegrationClient(ApiKeyVault(context)) }
    val scope=rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var recipe by remember { mutableStateOf("[]") }
    var task by remember { mutableStateOf("") }
    var orchestrationOperation by remember { mutableStateOf("provider") }
    var orchestrationProject by remember { mutableStateOf("") }
    var subtasks by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf("") }
    fun run(block: suspend () -> String) { busy=true; scope.launch { try { output=withContext(Dispatchers.IO) { runCatching { block() }.getOrElse { "Failed (${it.javaClass.simpleName}); verify recipe, connections and provider configuration." } } } finally { revision++; busy=false } } }
    val skills=remember(revision) { records.rows("skills") }
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Automation", "Build a repeatable routine.", "Save prompts and tool recipes, then run them with the right context.")
    Text("Reusable prompts and MCP tool recipes. Review recipes before execution; tools may change remote data. Script execution is unavailable in this build.")
    OutlinedTextField(title,{title=it},label={Text("Skill name")})
    OutlinedTextField(prompt,{prompt=it},label={Text("Prompt")})
    OutlinedTextField(recipe,{recipe=it},label={Text("Tools JSON: [{connection, tool, arguments}]")})
    TextButton(enabled=!busy && title.isNotBlank() && prompt.isNotBlank(),onClick={run {
        records.put("skills",JSONObject().put("id",editing.ifBlank { UUID.randomUUID().toString() }).put("title",title).put("prompt",prompt).put("tools",JSONArray(recipe)))
        "Skill saved"
    }}) { Text("Save skill") }
    TextButton(enabled=!busy,onClick={run {
        records.put("skills",JSONObject().put("id","builtin-review").put("title","Review architecture and conventions").put("prompt","Review the supplied task for architecture risks, conventions and test gaps. Give actionable findings.").put("tools",JSONArray()))
        "Review skill installed"
    }}) { Text("Install review skill") }
    OutlinedTextField(task,{task=it},label={Text("Task for skill")})
    val suggested=Skills.suggest(task,skills)
    if(suggested!=null) Text("Suggested skill: ${suggested.optString("title")}")
    skills.forEach { skill ->
        Text(skill.optString("title"))
        WorkbenchActions {
            TextButton(enabled=!busy,onClick={editing=skill.getString("id"); title=skill.optString("title"); prompt=skill.optString("prompt"); recipe=skill.optJSONArray("tools")?.toString() ?: "[]"}) {Text("Edit")}
            TextButton(enabled=!busy && task.isNotBlank(),onClick={run { com.jarves.mh.capabilities.capability(context,"skills.run",JSONObject().put("id",skill.getString("id")).put("task",task)).toString() }}) {Text("Execute")}
            TextButton(enabled=!busy,onClick={run {records.remove("skills",skill.getString("id")); "Skill removed"}}) {Text("Remove")}
        }
    }
    Text("Multi-agent analysis",style=MaterialTheme.typography.titleMedium)
    Text("Two or three independent provider subtasks run in parallel, followed by model review. Provider analysis requires two enabled provider connections. Native terminal/build subtasks use the shared project host and serialize; stop the worker first. Final model review requires an enabled provider.")
    OutlinedTextField(orchestrationOperation,{orchestrationOperation=it},label={Text("Subtask operation: provider, terminal or build")})
    OutlinedTextField(orchestrationProject,{orchestrationProject=it},label={Text("Registered project ID for native subtasks")})
    OutlinedTextField(subtasks,{subtasks=it},label={Text("One subtask per line (2–3)")})
    TextButton(enabled=!busy && subtasks.lines().count { it.isNotBlank() } in 2..3,onClick={busy=true; scope.launch {
        try { output=AgentOrchestrator(store,http,records).run(subtasks.lines().filter { it.isNotBlank() },context.applicationContext as android.app.Application,orchestrationProject,orchestrationOperation) }
        catch(e: Exception) { output="Orchestration failed (${e.javaClass.simpleName}); check configured providers" }
        finally {busy=false; revision++}
    }}) {Text("Run parallel analysis and review")}
    remember(revision) { records.rows("orchestration") }.takeLast(5).forEach { Text("${it.optString("status")}: ${it.optString("text").take(2000)}") }
    if(busy) LinearProgressIndicator()
    if(output.isNotBlank()) Text(output.take(16000))
    }
}
