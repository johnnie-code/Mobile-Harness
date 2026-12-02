package com.jarves.mh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jarves.mh.pocketforge.PocketforgeSettings
import com.jarves.mh.ui.theme.AppThemeMode

val phoneBuiltIns = listOf(
    com.jarves.mh.model.AgentKind.CLAUDE_CODE,
    com.jarves.mh.model.AgentKind.ANTIGRAVITY,
    com.jarves.mh.model.AgentKind.DEEPSEEK_HARNESS,
    com.jarves.mh.model.AgentKind.POCKETFORGE,
)

data class PhoneAgentRow(
    val id: String, val name: String, val description: String, val state: String,
    val selected: Boolean = false, val enabled: Boolean = true,
)

internal fun agentMark(id: String): Pair<String, Color> = when(id) {
    "claude-code" -> "✳" to Color(0xFFD99A7E)
    "antigravity" -> "AG" to Color(0xFF9CB4F6)
    "deepseek-harness" -> "DS" to Color(0xFF819DFF)
    "pocketforge" -> "PF" to Color(0xFFB4A0E8)
    "pi" -> "π" to Color(0xFFF2BD76)
    "crush" -> ">_" to Color(0xFFEA91C4)
    "copilot" -> "GC" to Color(0xFFB4C9D4)
    "miii" -> "mi" to Color(0xFF8BC5B4)
    "opencode" -> "OC" to Color(0xFFC6CDD6)
    "kilo" -> "K" to Color(0xFFE5D481)
    "clai" -> "cl" to Color(0xFF80CBB6)
    else -> id.take(2).uppercase() to Color(0xFFA4B4CC)
}

/** One selection surface. Selection never creates or opens a project. */
@Composable fun PhoneAgentsScreen(
    rows: List<PhoneAgentRow>, open: (String)->Unit,
    onProjects: ()->Unit = {}, setup: @Composable ()->Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    val selected=rows.firstOrNull { it.selected }
    val filtered=rows.filter { it.name.contains(query,true) || it.description.contains(query,true) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().testTag("agents-screen")) {
        Column(Modifier.padding(horizontal=KageSpace.md,vertical=KageSpace.md),verticalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            Text("Agents",style=MaterialTheme.typography.headlineMedium)
            Text("Choose your agent. Bring your ideas to Chat.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize().testTag("agent-list"),contentPadding=PaddingValues(start=KageSpace.md,end=KageSpace.md,bottom=KageSpace.lg),verticalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            if(selected!=null) item(key="selection") {
                Surface(shape=RoundedCornerShape(KageRadius.card),color=MaterialTheme.colorScheme.primary.copy(alpha=.08f),border=BorderStroke(KageSize.border,MaterialTheme.colorScheme.primary.copy(alpha=.3f))) {
                    Column(Modifier.padding(KageSpace.sm),verticalArrangement=Arrangement.spacedBy(KageSpace.xxs)) {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
                            KageAgentMark(selected.id,36)
                            Column(Modifier.weight(1f)) {Text(selected.name,style=MaterialTheme.typography.titleMedium);Text("Selected for Chat",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                            TextButton(onClick=onProjects,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Chat");Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.size(18.dp))}
                        }
                        setup()
                    }
                }
            }
            if(rows.isNotEmpty() && rows.none {it.enabled}) item(key="switch-explanation") {
                Text("An agent operation is active. Stop the current turn or wait for setup before switching agents.",style=MaterialTheme.typography.bodySmall)
            }
            item(key="search") {
                OutlinedTextField(query,{query=it},placeholder={Text("Find an agent")},singleLine=true,
                    leadingIcon={Icon(Icons.Default.Search,null)},
                    trailingIcon={if(query.isNotEmpty()) IconButton(onClick={query=""}) {Icon(Icons.Default.Close,"Clear search")}},
                    shape=RoundedCornerShape(KageRadius.brand),modifier=Modifier.fillMaxWidth())
            }
            items(filtered,key={it.id}) { row -> PhoneAgentCard(row) {open(row.id)} }
            if(filtered.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(KageSpace.lg),horizontalAlignment=Alignment.CenterHorizontally) {
                Icon(Icons.Default.Search,null,Modifier.size(32.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp));Text("No matching agents",style=MaterialTheme.typography.titleMedium)
                TextButton(onClick={query=""}) {Text("Clear search")}
            } }
        }
    }
}

@Composable private fun PhoneAgentCard(row: PhoneAgentRow,onClick: ()->Unit) {
    val (mark,accent)=agentMark(row.id)
    val statusColor=when {
        row.state=="Ready" -> MaterialTheme.colorScheme.tertiary
        row.state in setOf("Checking", "Installing", "Running") -> MaterialTheme.colorScheme.primary
        row.state=="Needs attention" || row.state.startsWith("Needs setup") -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(onClick=onClick,enabled=row.enabled,modifier=Modifier.fillMaxWidth().testTag("agent:${row.id}"),
        shape=RoundedCornerShape(KageRadius.card),color=if(row.selected) MaterialTheme.colorScheme.primary.copy(alpha=.06f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border=BorderStroke(KageSize.border,if(row.selected) MaterialTheme.colorScheme.primary.copy(alpha=.65f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f))) {
        Row(Modifier.padding(start=KageSpace.md,end=KageSpace.sm,top=KageSpace.md,bottom=KageSpace.md).heightIn(min=KageSize.row),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
            Surface(shape=RoundedCornerShape(KageRadius.brand),color=accent.copy(alpha=.12f),border=BorderStroke(KageSize.border,accent.copy(alpha=.25f))) {
                Box(Modifier.size(KageSize.mark),contentAlignment=Alignment.Center) {Text(mark,color=MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.Bold,style=if(mark.length==1) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)}
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(KageSpace.xxs)) {
                Text(row.name,style=MaterialTheme.typography.titleMedium,)
                Text(row.description,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,)
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Surface(color=statusColor.copy(alpha=.1f),shape=RoundedCornerShape(KageRadius.badge)) {
                        Row(Modifier.padding(horizontal=KageRadius.badge,vertical=KageSize.badgeInset),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(KageSpace.xxs)) {
                            Box(Modifier.size(KageSize.dot).background(statusColor,CircleShape))
                            Text(row.state,color=statusColor,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(if(row.selected) "Selected" else "Set up agent",color=if(row.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,style=MaterialTheme.typography.labelSmall)
                }
            }
            Icon(if(row.selected) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                if(row.selected) "Selected agent" else "Set up ${row.name}",tint=if(row.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(KageSize.icon))
        }
    }
}

@Composable fun AgentSessionAccess(state: AppUiState, model: MainViewModel, includeCredentials: Boolean = true) {
    if(state.phoneAgentName==null || (!state.phoneModelPicker && !state.phoneSetupFailed && !state.phoneLoginNeeded && !state.phoneInstalling && state.phoneSetupMessage in listOf(null,"Ready on this phone","Runs locally with Claude Code.","Sign-in saved on this phone"))) return
    var diagnostics by remember(state.phoneAgentName) { mutableStateOf<String?>(null) }
    var value by remember(state.phoneAgentName,state.phoneLoginLabel) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal=KageSpace.md,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text(state.phoneAgentName,style=MaterialTheme.typography.titleMedium)
        if(state.isRunning) Text("Stop the current turn to switch agents.",style=MaterialTheme.typography.bodySmall)
        if(state.phoneInstalling) OperationProgress(state.phoneSetupMessage ?: state.phoneSetupStage)
        else state.phoneSetupMessage?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
        if(state.phoneSetupFailed && !state.phoneInstalling) {
            TextButton(onClick=model::retryPhoneAgentSetup,modifier=Modifier.heightIn(min=KageSize.control)) { Text("Try again") }
        }
        if(state.phoneSetupFailed && !state.phoneInstalling) {
            TextButton(onClick={diagnostics=model.phoneSetupDiagnostics()},modifier=Modifier.heightIn(min=KageSize.control)) { Text("View install log") }
        }
        if(state.phoneInstalling && state.phoneCanCancelSetup) {
            TextButton(onClick=model::cancelPhoneAgentSetup,modifier=Modifier.heightIn(min=KageSize.control)) { Text("Cancel installation") }
        }
        if(includeCredentials && state.phoneModelPicker && !state.phoneLoginNeeded && !state.phoneInstalling) {
            TextButton(onClick=model::editPhoneAgentLogin,enabled=!state.isRunning,modifier=Modifier.heightIn(min=KageSize.control)) { Text("Change API key") }
        }
        if(state.phoneModelPicker && state.phoneModels.isNotEmpty() && !state.phoneInstalling) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick={expanded=true},enabled=!state.isRunning,modifier=Modifier.heightIn(min=KageSize.control)) {
                    Text("Model: " + (state.phoneModels.firstOrNull {it.first==state.phoneSelectedModel}?.second ?: "Choose model"))
                }
                DropdownMenu(expanded,onDismissRequest={expanded=false},modifier=Modifier.heightIn(max=320.dp)) {
                    state.phoneModels.forEach { (key,name) ->
                        DropdownMenuItem(text={Text(name)},onClick={model.selectPhoneModel(key);expanded=false},modifier=Modifier.heightIn(min=KageSize.control))
                    }
                }
            }
        }
        if(includeCredentials && (if(state.agentKind==com.jarves.mh.model.AgentKind.ANTIGRAVITY && state.guestAgentId==null) state.antigravityAuth.status!=com.jarves.mh.runtime.AntigravityAuthStatus.SIGNED_IN else state.phoneLoginNeeded) && !state.phoneInstalling) {
            if(state.agentKind==com.jarves.mh.model.AgentKind.ANTIGRAVITY && state.guestAgentId==null) {
                state.antigravityAuth.authorizationUrl?.let { url ->
                    val context=LocalContext.current
                    TextButton(onClick={context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)))}) { Text("Open Google sign-in") }
                }
                TextButton(onClick=model::startAntigravityLogin) { Text("Sign in with Google") }
            }
            OutlinedTextField(value,{value=it},label={Text(state.phoneLoginLabel)},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(enabled=value.isNotBlank(),onClick={model.saveAgentLogin(value);value=""},modifier=Modifier.heightIn(min=KageSize.control)) { Text("Sign in") }
        }
    }
    diagnostics?.let { log ->
        AlertDialog(onDismissRequest={diagnostics=null},title={Text("Install log")},
            text={androidx.compose.foundation.text.selection.SelectionContainer { Text(log,style=MaterialTheme.typography.bodySmall,
                modifier=Modifier.heightIn(max=320.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) }},
            confirmButton={TextButton(onClick={diagnostics=null},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Close")}})
    }

}
@Composable fun AppWideSettings(state: AppUiState, model: MainViewModel) {
    val context=LocalContext.current
    var page by rememberSaveable { mutableStateOf("") }
    val nav=LocalKageNavigation.current
    DisposableEffect(page) {nav.detailVisibility(page.isNotBlank());onDispose {nav.detailVisibility(false)}}
    if(page.isNotBlank()) {
        androidx.activity.compose.BackHandler {page=""}
        when(page) {
            "phone" -> PhoneControlScreen {page=""}
            "instructions" -> OwnerInstructionsScreen {page=""}
            "skills" -> SkillsScreen(state.activeProject?.id,nav.agentId,model.agentRows(state).map {it.id to it.name}) {page=""}
            "plugins" -> PluginsScreen(nav.agentId,model.agentRows(state).map {it.id to it.name}) {page=""}
            else -> RestoredSettings(state,model) {page=""}
        }
        return
    }
    val settings=remember { PocketforgeSettings(context) }
    val prefs=remember {context.getSharedPreferences("app-wide",0)}
    var endpoint by remember { mutableStateOf(settings.endpoint) }
    var token by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(prefs.getString("device-name",android.os.Build.MODEL).orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text("Settings",style=MaterialTheme.typography.headlineMedium); Spacer(Modifier.height(8.dp));Text("Make kage yours.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SettingsSection("Connection", "Your server and access key") {
            OutlinedTextField(endpoint,{endpoint=it;saved=false},label={Text("Server URL")},singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(token,{token=it;saved=false},label={Text(if(settings.hasToken()) "Replace access key" else "Access key")},visualTransformation=PasswordVisualTransformation(),singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
        } }
        item { SettingsSection("Device", "The name shown to your server") {
            OutlinedTextField(name,{name=it;saved=false},label={Text("Device name")},singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
            Button(onClick={settings.endpoint=endpoint;if(token.isNotBlank()) settings.saveToken(token);prefs.edit().putString("device-name",name.trim()).apply();token="";saved=true},modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control),shape=RoundedCornerShape(12.dp)) {Text(if(saved) "Changes saved" else "Save changes")}
        } }
        item { SettingsSection("Appearance", "Choose how kage looks") {
            AppThemeMode.entries.forEach { mode ->
                Surface(onClick={model.setThemeMode(mode)},shape=RoundedCornerShape(12.dp),color=if(state.themeMode==mode) MaterialTheme.colorScheme.primary.copy(alpha=.08f) else MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal=12.dp).heightIn(min=KageSize.control),verticalAlignment=Alignment.CenterVertically) {
                        Text(mode.name.lowercase().replaceFirstChar {it.uppercase()},modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        if(state.themeMode==mode) Icon(Icons.Default.Check,"Selected appearance",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(KageSize.icon))
                    }
                }
            }
        } }
        item { SettingsSection("Agent workspace", "Instructions and tools used on the next turn") {
            KageListItem("Skills","Browse, import and enable per agent",onClick={page="skills"})
            KageListItem("Phone control","Android actions · agent consent and audit log",onClick={page="phone"})
            KageListItem("Owner instructions","Global AGENTS.md and USER.md · version history",onClick={page="instructions"})
            KageListItem("Plugins","MCP servers · tools and permissions per agent",onClick={page="plugins"})
            KageListItem("All settings","Connections, automation, backup, runtime, language and diagnostics",onClick={page="advanced"})
        } }
        item { SettingsSection("About", "kage · ${com.jarves.mh.BuildConfig.VERSION_NAME} (${com.jarves.mh.BuildConfig.VERSION_CODE})") {Text("A workspace that goes with you.",style=MaterialTheme.typography.bodyMedium)} }
    }
}

@Composable internal fun SettingsSection(title: String,subtitle: String,content: @Composable ColumnScope.()->Unit) {
    KageCard(Modifier.fillMaxWidth()) {
            Text(title,style=MaterialTheme.typography.titleMedium)
            Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(0.dp));content()
    }
}

@Composable private fun RestoredSettings(state: AppUiState, model: MainViewModel, back: ()->Unit) {
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick=back,modifier=Modifier.statusBarsPadding()) {Text("Back to Settings")}
        SettingsScreen(
            state=state,onOpenAgents=LocalKageNavigation.current.pickAgent,
            onSaveProvider=model::updateProvider,onDiscoverModels=model::discoverModels,onValidateProvider=model::validateProvider,
            onSetThemeMode=model::setThemeMode,onSetLanguage=model::setLanguage,onPing=model::pingApi,onClearTerminal=model::clearTerminal,
            getSavedApiKey=model::getSavedApiKey,getSavedApiKeys=model::getSavedApiKeys,
            onAddApiKey=model::addApiKey,onActivateApiKey=model::activateApiKey,onRemoveApiKey=model::removeApiKey,
            onInstallDevStack={model.installDevStack(it)},onRemoveDevStack=model::removeDevStack,
            onInstallAgent=model::installAgent,onCheckAgentUpdates=model::checkAgentUpdates,onUpdateAgent=model::updateAgent,
            onStartAntigravityLogin=model::startAntigravityLogin,onSubmitAntigravityCode=model::submitAntigravityCode,
            onLogoutAntigravity=model::logoutAntigravity,onRefreshAntigravityModels=model::refreshAntigravityModels,
            onSetAntigravityModel=model::setAntigravityModel,onSetAntigravityEffort=model::setAntigravityEffort,
            initialDebugUpdateManifestUrl=model.debugUpdateManifestUrl(),onSetDebugUpdateManifestUrl=model::setDebugUpdateManifestUrl,
            onClearDebugUpdateManifestUrl=model::clearDebugUpdateManifestUrl,onRefreshDiagnostics=model::refreshDeveloperDiagnostics,
            onStopInactiveProcesses=model::stopInactiveDeveloperProcesses,onClearRuntimeCache=model::clearDeveloperRuntimeCache,
        )
    }
}
