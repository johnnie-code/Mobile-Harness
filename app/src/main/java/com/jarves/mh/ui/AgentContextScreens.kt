package com.jarves.mh.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jarves.mh.instructions.AgentContextStore
import com.jarves.mh.instructions.ManagedInstructions

@Composable internal fun OwnerInstructionsScreen(back: ()->Unit = {}) {
    val context=LocalContext.current
    val store=remember { AgentContextStore(context) }
    var file by remember { mutableStateOf("USER.md") }
    var saved by remember(file) { mutableStateOf(store.read(file)) }
    var draft by remember(file) { mutableStateOf(saved) }
    var reviewing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var history by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    fun leave() { if(draft!=saved) discard=true else back() }
    BackHandler { leave() }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick={leave()}) { Text("Back to Settings") }
        Text("Owner instructions",style=MaterialTheme.typography.headlineMedium)
        Text("USER.md describes you and how to address you. AGENTS.md contains house rules for every project. Saved documents are included with each new turn; local Claude and Codex config files also receive a managed block at spawn.",style=MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("USER.md","AGENTS.md").forEach { name -> FilterChip(selected=file==name,onClick={if(draft==saved) {file=name;history=false} else error="Save or revert your draft before switching documents."},label={Text(name)}) } }
        OutlinedTextField(draft,{draft=it;error=""},label={Text(file)},modifier=Modifier.fillMaxWidth().heightIn(min=280.dp),textStyle=LocalTextStyle.current.copy(fontFamily=FontFamily.Monospace))
        Row { Button(onClick={reviewing=true},enabled=draft!=saved && draft.length<=AgentContextStore.MAX_TEXT) { Text("Review changes") };TextButton(onClick={draft=saved;error=""},enabled=draft!=saved) {Text("Revert draft")} }
        Text("${draft.length} / ${AgentContextStore.MAX_TEXT} characters · ${remember(revision,file) {store.versions(file).size}} saved versions",style=MaterialTheme.typography.labelSmall)
        TextButton(onClick={history=!history}) {Text("Version history")}
        if(history) remember(revision,file) {store.versions(file)}.forEach { version -> OutlinedButton(onClick={draft=version.readText()}) {Text("Restore draft · ${java.util.Date(version.name.substringBefore('-').toLongOrNull() ?: 0)}")} }
        if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
    }
    if(reviewing) KageSheet(onDismiss={reviewing=false}) {
        Text("Review $file",style=MaterialTheme.typography.titleLarge)
        Text(ManagedInstructions.diff(saved,draft),modifier=Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState()),fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
        Button(onClick={runCatching {store.save(file,draft)}.onSuccess {saved=draft;revision++;reviewing=false}.onFailure {error=it.message.orEmpty();reviewing=false}}) {Text("Save version")}
    }
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("Discard unsaved changes?")},confirmButton={TextButton(onClick={discard=false;back()}) {Text("Discard")}},dismissButton={TextButton(onClick={discard=false}) {Text("Keep editing")}})
}

@Composable internal fun SkillsScreen(project: String?, initialAgent: String, agents: List<Pair<String,String>>, back: ()->Unit = {}) {
    val context=LocalContext.current
    val store=remember {AgentContextStore(context)}
    var agent by remember {mutableStateOf(initialAgent)}
    var revision by remember {mutableIntStateOf(0)}
    var name by remember {mutableStateOf("")}
    var content by remember {mutableStateOf("")}
    var projectScope by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) runCatching {
            val text=context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {it.readTextBounded()} ?: error("Cannot open document")
            content=text
        }.onFailure {error=it.message.orEmpty()}
    }
    BackHandler(onBack=back)
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        TextButton(onClick=back) {Text("Back")}
        Text("Skills",style=MaterialTheme.typography.headlineMedium)
        Text("Reusable Markdown instructions, included automatically on each turn for agents you enable. Global skills apply to all projects. Project skills apply only to this project.",style=MaterialTheme.typography.bodySmall)
        var pickAgent by remember {mutableStateOf(false)}
        Box { OutlinedButton(onClick={pickAgent=true}) {Text(agents.firstOrNull {it.first==agent}?.second ?: agent)}
            DropdownMenu(expanded=pickAgent,onDismissRequest={pickAgent=false}) { agents.forEach { (id,label) -> DropdownMenuItem(text={Text(label)},onClick={agent=id;pickAgent=false}) } }
        }
        val skills=remember(revision,project) {store.skills(project)}
        if(skills.isEmpty()) KageEmptyState("No skills yet","Import a SKILL.md or write a reusable instruction below.")
        skills.forEach { skill -> SettingsSection(skill.name,if(skill.scope=="global") "Global · SKILL.md" else "This project · SKILL.md") {
            Row {Text("Use for this agent",Modifier.weight(1f));Switch(remember(revision,agent) {store.enabled(agent,skill)},{store.toggle(agent,skill,it);revision++})}
            var expanded by remember {mutableStateOf(false)}
            TextButton(onClick={expanded=!expanded}) {Text(if(expanded) "Hide instructions" else "Read instructions")}
            if(expanded) Text(skill.text,style=MaterialTheme.typography.bodySmall)
        } }
        SettingsSection("Import skill","Markdown only · maximum 64 KiB. An existing name in this scope is replaced.") {
            OutlinedTextField(name,{name=it},label={Text("Skill name")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={import.launch(arrayOf("text/*","application/octet-stream"))}) {Text("Choose SKILL.md")}
            OutlinedTextField(content,{content=it},label={Text("Instructions")},modifier=Modifier.fillMaxWidth().heightIn(min=140.dp))
            if(!project.isNullOrBlank()) Row {Text("Only this project",Modifier.weight(1f));Switch(projectScope,{projectScope=it})}
            Button(enabled=name.isNotBlank() && content.isNotBlank(),onClick={runCatching {store.importSkill(name,content,if(projectScope)project else null)}.onSuccess {revision++;name="";content="";error=""}.onFailure {error=it.message.orEmpty()}}) {Text("Import skill")}
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}

private fun java.io.Reader.readTextBounded(): String {
    val text=CharArray(AgentContextStore.MAX_TEXT+1)
    var count=0
    while(count<text.size) {val read=read(text,count,text.size-count);if(read<0)break;count+=read}
    require(count<=AgentContextStore.MAX_TEXT) {"Skill exceeds 64 KiB"}
    return String(text,0,count)
}

@Composable internal fun ComposerContextTools(agent: String, project: String?, selectedPlugin: String?, selectPlugin: (String?)->Unit) {
    val context=LocalContext.current
    val store=remember {AgentContextStore(context)}
    var panel by remember {mutableStateOf("")}
    var revision by remember {mutableIntStateOf(0)}
    val skills=remember(revision,project) {store.skills(project)}
    val count=skills.count {store.enabled(agent,it)}
    val toolAgent=when(agent) {"claude-code"->"claude";"deepseek-harness"->"deepseek";else->agent}
    val plugins=com.jarves.mh.plugins.McpPluginStore(context)
    val external=plugins.list()
    val toolsEnabled=com.jarves.mh.capabilities.AgentToolAccess.enabled(context,toolAgent)
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        TextButton(onClick={panel="plugins"}) {Text("@")}
        TextButton(onClick={panel="skills"}) {Text("Skills · $count")}
        if(selectedPlugin!=null) InputChip(selected=true,onClick={selectPlugin(null)},label={Text((external.firstOrNull {it.id==selectedPlugin}?.name ?: "App tools")+" ×")})
    }
    if(panel=="plugins") KageSheet(onDismiss={panel=""}) {
        Text("Plugin context",style=MaterialTheme.typography.titleLarge)
        Text("App tools expose the local MCP tools. Access must first be enabled for this agent in Settings → Plugins. A context chip does not grant permission.",style=MaterialTheme.typography.bodySmall)
        KageListItem("App tools",if(toolsEnabled) "Enabled for this agent · add context to this prompt" else "Not enabled · configure in Settings → Plugins",onClick={if(toolsEnabled) {selectPlugin("app-tools");panel=""}})
        external.forEach { plugin ->
            val enabled=plugins.enabled(toolAgent,plugin)
            KageListItem(plugin.name,if(enabled) "Enabled · add context" else "Disabled for this agent",onClick={if(enabled) {selectPlugin(plugin.id);panel=""}})
        }
    }
    if(panel=="skills") KageSheet(onDismiss={panel=""}) {
        Text("Skills for this agent",style=MaterialTheme.typography.titleLarge)
        Text("Enabled skills are included automatically on the next turn. Import skills in Settings → Skills.",style=MaterialTheme.typography.bodySmall)
        Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
            if(skills.isEmpty()) KageEmptyState("No skills imported","Open Settings → Skills to add a SKILL.md.")
            skills.forEach { skill -> Row {Column(Modifier.weight(1f)) {Text(skill.name);Text(if(skill.scope=="global") "Global" else "This project",style=MaterialTheme.typography.labelSmall)};Switch(store.enabled(agent,skill),{store.toggle(agent,skill,it);revision++})} }
        }
    }
}
