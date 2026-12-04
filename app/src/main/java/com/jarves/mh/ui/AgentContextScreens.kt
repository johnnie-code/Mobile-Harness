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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.jarves.mh.instructions.AgentContextStore
import com.jarves.mh.instructions.ManagedInstructions

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun OwnerInstructionsScreen(back: ()->Unit = {}) {
    val context=LocalContext.current
    val store=remember { AgentContextStore(context) }
    var file by remember { mutableStateOf("USER.md") }
    var error by remember { mutableStateOf("") }
    var loadFailed by remember(file) {mutableStateOf(false)}
    var saved by remember(file) { mutableStateOf(runCatching {store.read(file)}.getOrElse {loadFailed=true;error="Couldn’t read $file. Free storage or restore file access, then retry loading."; ""}) }
    var draft by remember(file) { mutableStateOf(saved) }
    var reviewing by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var versions by remember {mutableStateOf<List<java.io.File>>(emptyList())}
    fun loadHistory() {runCatching {store.versions(file)}.onSuccess {versions=it}.onFailure {error="Couldn’t load version history. Check app storage, then try Version history again."}}
    fun leave() { if(draft!=saved) discard=true else back() }
    BackHandler { leave() }
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(KageSpace.lg),verticalArrangement=Arrangement.spacedBy(KageSpace.md)) {
        TextButton(onClick={leave()},modifier=Modifier.heightIn(min=KageSize.control)) { Text("Back to Settings") }
        WorkbenchHeading("Agent workspace", "Your rules, remembered.", "Review and version the instructions that guide your agents.")
        Text("USER.md describes you and how to address you. AGENTS.md contains house rules. Every app-managed chat turn includes saved instructions. Local launches reassert managed Claude, Codex, MiMo and freebuff files; writing a Codex file does not add a Codex runtime.",style=MaterialTheme.typography.bodySmall)
        Text("Priority: USER.md → global AGENTS.md → project AGENTS.md → per-agent instructions. The current user request takes precedence.",style=MaterialTheme.typography.bodySmall)
        Text("Freebuff’s Cloud PC HOME is synchronized when opened. Already running terminal sessions may cache instructions; start a new session in the CLI after edits. Other catalog terminals have no verified global instruction mapping yet.",style=MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) { listOf("USER.md","AGENTS.md").forEach { name -> FilterChip(modifier=Modifier.heightIn(min=KageSize.control),selected=file==name,onClick={if(draft==saved) {file=name;history=false;error=""} else error="Save or revert your draft before switching documents."},label={Text(name)}) } }
        OutlinedTextField(draft,{draft=it},label={Text(file)},modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control*4),textStyle=LocalTextStyle.current.copy(fontFamily=FontFamily.Monospace))
        if(draft.length>AgentContextStore.MAX_TEXT) Text("Shorten this document to 65,536 characters before saving.",color=MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            Button(modifier=Modifier.heightIn(min=KageSize.control),onClick={reviewing=true},enabled=!loadFailed && draft!=saved && draft.length<=AgentContextStore.MAX_TEXT) { Text("Review changes") }
            TextButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={draft=saved;error=""},enabled=draft!=saved) {Text("Revert draft")}
        }
        Text("${draft.length} / ${AgentContextStore.MAX_TEXT} characters",style=MaterialTheme.typography.labelSmall)
        TextButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={history=!history;if(history)loadHistory()}) {Text("Version history")}
        if(history) {
            if(versions.isEmpty()) KageEmptyState("No saved versions","Save your first change to create a version.")
            versions.forEach { version -> OutlinedButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={runCatching {version.readText()}.onSuccess {draft=it;error=""}.onFailure {error="Couldn’t read this version. Keep your current draft and choose another saved version."}}) {Text("Restore draft · ${java.util.Date(version.name.substringBefore('-').toLongOrNull() ?: 0)}")} }
        }
        if(error.isNotBlank()) SettingsSection("Instructions need attention",error) {
            Text("Your draft stays here. Retry saving with Review changes, or reload the saved document after copying any unsaved text.",style=MaterialTheme.typography.bodySmall)
            TextButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={runCatching {store.read(file)}.onSuccess {saved=it;loadFailed=false;if(draft.isEmpty())draft=it;error=""}.onFailure {error="Still couldn’t read $file. Check app storage and retry loading."}}) {Text("Retry loading")}
        }
    }
    if(reviewing) KageSheet(onDismiss={reviewing=false}) {
        Text("Review $file",style=MaterialTheme.typography.titleLarge)
        Text(ManagedInstructions.diff(saved,draft),modifier=Modifier.heightIn(max=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp/2).verticalScroll(rememberScrollState()),fontFamily=FontFamily.Monospace,style=MaterialTheme.typography.bodySmall)
        Button(modifier=Modifier.heightIn(min=KageSize.control),onClick={runCatching {store.save(file,draft)}.onSuccess {saved=draft;error="";reviewing=false;if(history)loadHistory()}.onFailure {error="Couldn’t save this version. Check app storage and remove reserved kage marker lines, then try Review changes again. Your draft is preserved.";reviewing=false}}) {Text("Save version")}
    }
    if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("Discard unsaved changes?")},confirmButton={TextButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={discard=false;back()}) {Text("Discard")}},dismissButton={TextButton(modifier=Modifier.heightIn(min=KageSize.control),onClick={discard=false}) {Text("Keep editing")}})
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
        }.onFailure {error="Couldn’t read this skill. Choose a readable Markdown document up to 65,536 characters and try again."}
    }
    BackHandler(onBack=back)
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(KageSpace.lg),verticalArrangement=Arrangement.spacedBy(KageSpace.md)) {
        TextButton(onClick=back,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Back")}
        WorkbenchHeading("Agent workspace", "Teach your agent a skill.", "Reusable instructions, scoped to the right project and agent.")
        Text("Reusable Markdown instructions, included automatically on each turn for agents you enable. Global skills apply to all projects. Project skills apply only to this project.",style=MaterialTheme.typography.bodySmall)
        var pickAgent by remember {mutableStateOf(false)}
        Box { OutlinedButton(onClick={pickAgent=true},modifier=Modifier.heightIn(min=KageSize.control)) {Text(agents.firstOrNull {it.first==agent}?.second ?: agent)}
            DropdownMenu(expanded=pickAgent,onDismissRequest={pickAgent=false}) { agents.forEach { (id,label) -> DropdownMenuItem(text={Text(label)},onClick={agent=id;pickAgent=false}) } }
        }
        val skills=remember(revision,project) {store.skills(project)}
        if(skills.isEmpty()) KageEmptyState("No skills yet","Import a SKILL.md or write a reusable instruction below.")
        skills.forEach { skill -> SettingsSection(skill.name,if(skill.scope=="global") "Global · SKILL.md" else "This project · SKILL.md") {
            Row {Text("Use for this agent",Modifier.weight(1f));Switch(remember(revision,agent) {store.enabled(agent,skill)},{store.toggle(agent,skill,it);revision++})}
            var expanded by remember {mutableStateOf(false)}
            TextButton(onClick={expanded=!expanded},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(expanded) "Hide instructions" else "Read instructions")}
            if(expanded) Text(skill.text,style=MaterialTheme.typography.bodySmall)
        } }
        SettingsSection("Import skill","Markdown only · maximum 65,536 characters. An existing name in this scope is replaced.") {
            OutlinedTextField(name,{name=it},label={Text("Skill name")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={import.launch(arrayOf("text/*","application/octet-stream"))},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Choose SKILL.md")}
            OutlinedTextField(content,{content=it},label={Text("Instructions")},modifier=Modifier.fillMaxWidth().heightIn(min=140.dp))
            if(!project.isNullOrBlank()) Row {Text("Only this project",Modifier.weight(1f));Switch(projectScope,{projectScope=it})}
            Button(modifier=Modifier.heightIn(min=KageSize.control),enabled=name.isNotBlank() && content.isNotBlank(),onClick={runCatching {store.importSkill(name,content,if(projectScope)project else null)}.onSuccess {revision++;name="";content="";error=""}.onFailure {error="Couldn’t save the skill. Check the name and instructions, then try Import skill again."}}) {Text("Import skill")}
            if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        }
    }
}

private fun java.io.Reader.readTextBounded(): String {
    val text=CharArray(AgentContextStore.MAX_TEXT+1)
    var count=0
    while(count<text.size) {val read=read(text,count,text.size-count);if(read<0)break;count+=read}
    require(count<=AgentContextStore.MAX_TEXT) {"Skill exceeds 65,536 characters"}
    return String(text,0,count)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ComposerContextTools(agent: String, project: String?, selectedPlugin: String?, promptInsert: ((String)->Unit)? = null, commands: (()->Unit)? = null, voice: (@Composable ()->Unit)? = null, selectPlugin: (String?)->Unit) {
    val context=LocalContext.current
    var panel by remember {mutableStateOf("")}
    val toolAgent=when(agent) {"claude-code"->"claude";"deepseek-harness"->"deepseek";else->agent}
    val plugins=com.jarves.mh.plugins.McpPluginStore(context)
    val external=plugins.list()
    val toolsEnabled=com.jarves.mh.capabilities.AgentToolAccess.enabled(context,toolAgent)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal=KageSpace.sm),horizontalArrangement=Arrangement.spacedBy(KageSpace.sm),verticalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
        TextButton(onClick={panel="plugins"},modifier=Modifier.heightIn(min=KageSize.control).semantics {contentDescription="Add plugin context"}) {Text("@")}
        if(commands!=null) TextButton(onClick=commands,modifier=Modifier.heightIn(min=KageSize.control).semantics {contentDescription="Prompt shortcuts"}) {Text("/")}
        if(promptInsert!=null) SavedPromptAction(promptInsert)
        ChatPlanAction(project.orEmpty(),LocalKageNavigation.current.chatKey)
        AgentSkillsAction(agent,project)
        voice?.invoke()
        if(selectedPlugin!=null) InputChip(modifier=Modifier.heightIn(min=KageSize.control),selected=true,onClick={selectPlugin(null)},label={Text((external.firstOrNull {it.id==selectedPlugin}?.name ?: "App tools")+" ×")})
    }
    if(panel=="plugins") KageSheet(onDismiss={panel=""}) {
        Text("Plugin context",style=MaterialTheme.typography.titleLarge)
        Text("App tools expose the local MCP tools. Access must first be enabled for this agent in Settings → Plugins. A context chip does not grant permission.",style=MaterialTheme.typography.bodySmall)
        KageListItem("App tools",enabled=toolsEnabled,maxSubtitleLines=Int.MAX_VALUE,subtitle=if(toolsEnabled) "Enabled for this agent · add context to this prompt" else "Not enabled · configure in Settings → Plugins",onClick={if(toolsEnabled) {selectPlugin("app-tools");panel=""}})
        external.forEach { plugin ->
            val enabled=plugins.enabled(toolAgent,plugin)
            KageListItem(plugin.name,enabled=enabled,maxTitleLines=Int.MAX_VALUE,maxSubtitleLines=Int.MAX_VALUE,subtitle=if(enabled) "Enabled · add context" else "Disabled for this agent",onClick={if(enabled) {selectPlugin(plugin.id);panel=""}})
        }
    }
}

/** Shared entry for the composer and the agent-chip sheet. No executable skill installation. */
@Composable internal fun AgentSkillsAction(agent: String, project: String?) {
    val context=LocalContext.current
    val store=remember {AgentContextStore(context)}
    var open by remember {mutableStateOf(false)}
    val revision=rememberAgentContextRevision()
    val skills=remember(revision,project,open) {store.skills(project)}
    val count=skills.count {store.enabled(agent,it)}
    TextButton(onClick={open=true},modifier=Modifier.heightIn(min=KageSize.control).semantics {contentDescription="Skills for current agent"}) {Text("Skills · $count")}
    if(open) KageSheet(onDismiss={open=false}) {
        Text("Skills for this agent",style=MaterialTheme.typography.titleLarge)
        Text("Enabled skills are included automatically on the next turn. Import skills in Settings → Skills.",style=MaterialTheme.typography.bodySmall)
        Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
            if(skills.isEmpty()) KageEmptyState("No skills imported","Open Settings → Skills to add a SKILL.md.")
            skills.forEach { skill -> Row {Column(Modifier.weight(1f)) {Text(skill.name);Text(if(skill.scope=="global") "Global" else "This project",style=MaterialTheme.typography.labelSmall)};Switch(store.enabled(agent,skill),{store.toggle(agent,skill,it)},modifier=Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp).semantics {contentDescription="Use ${skill.name} for this agent"})} }
        }
    }
}


@Composable private fun rememberAgentContextRevision(): Int {
    val context=LocalContext.current
    val preferences=remember(context) {context.getSharedPreferences(AgentContextStore.PREFERENCES,0)}
    var revision by remember {mutableIntStateOf(0)}
    DisposableEffect(preferences) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener {_,_->revision++}
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose {preferences.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    return revision
}
