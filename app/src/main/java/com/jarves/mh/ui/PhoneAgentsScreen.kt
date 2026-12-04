package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import com.jarves.mh.pocketforge.PocketforgeSettings
import com.jarves.mh.ui.theme.AppThemeMode

val phoneBuiltIns = com.jarves.mh.model.originalAgentKinds

/** Preserve the fork plugin/skill manager targets independently of the restored agents hub. */
internal fun pluginAgentTargets(): List<Pair<String, String>> = listOf(
    com.jarves.mh.model.AgentKind.CLAUDE_CODE,
    com.jarves.mh.model.AgentKind.ANTIGRAVITY,
    com.jarves.mh.model.AgentKind.DEEPSEEK_HARNESS,
    com.jarves.mh.model.AgentKind.POCKETFORGE,
).map { kind -> kind.stableId to when (kind) {
    com.jarves.mh.model.AgentKind.ANTIGRAVITY -> "Antigravity"
    com.jarves.mh.model.AgentKind.DEEPSEEK_HARNESS -> "DeepSeek"
    else -> kind.title
} } + com.jarves.mh.runtime.PhoneAgents.all.map { it.id to it.name }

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

@Composable fun AgentSessionAccess(state: AppUiState, model: MainViewModel, includeCredentials: Boolean = true) {
    if(state.phoneAgentName==null || (!state.phoneModelPicker && !state.phoneSetupFailed && !state.phoneLoginNeeded && !state.phoneInstalling && state.phoneSetupMessage in listOf(null,"Ready on this phone","Runs locally with Claude Code.","Sign-in saved on this phone"))) return
    var diagnostics by remember(state.phoneAgentName) { mutableStateOf<String?>(null) }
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
        if(includeCredentials && !state.phoneInstalling) {
            OutlinedButton(onClick={model.showAgentSetup(state.guestAgentId ?: state.agentKind.stableId)},enabled=!state.isRunning,modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control)) {
                Text(if(state.phoneLoginNeeded) "Finish agent setup" else "Account & browse models")
            }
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
            "skills" -> SkillsScreen(state.activeProject?.id,nav.agentId,pluginAgentTargets()) {page=""}
            "plugins" -> PluginsScreen(nav.agentId,pluginAgentTargets()) {page=""}
            else -> RestoredSettings(state,model,initialGroup=if(page=="about") "About" else "Connections") {page=""}
        }
        return
    }
    val settings=remember { PocketforgeSettings(context) }
    val prefs=remember {context.getSharedPreferences("app-wide",0)}
    var endpoint by remember { mutableStateOf(settings.endpoint) }
    var token by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(prefs.getString("device-name",android.os.Build.MODEL).orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    var preferencesSection by rememberSaveable { mutableStateOf("Index") }
    androidx.activity.compose.BackHandler(preferencesSection!="Index") {preferencesSection="Index"}
    LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item {
            Text("YOU / SETTINGS",style=MaterialTheme.typography.labelLarge)
            Text("Your workspace,\nyour rules.",style=MaterialTheme.typography.headlineLarge)
            Text("kage · ${com.jarves.mh.BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.bodySmall)
        }
        if(preferencesSection=="Index") {
            item {
                KageListItem("Models","Agents, providers and model access",Icons.Default.SmartToy,onClick={nav.navigate("Agents")})
                KageListItem("Devices & computers","Remote Cloud PC and SSH",Icons.Default.Computer,onClick={nav.navigate("Cloud PC")})
                KageListItem("Activity","Agent and device events",Icons.Default.History,onClick={nav.navigate("Activity")})
                KageListItem("Connection","Server address, access key and device identity",Icons.Default.Cloud,onClick={preferencesSection="Connection"})
                HorizontalDivider()
                KageListItem("Appearance","Theme and display preferences",Icons.Default.Palette,onClick={preferencesSection="Appearance"})
                HorizontalDivider()
                KageListItem("Agent workspace","Instructions, skills, plugins and phone access",Icons.Default.SmartToy,onClick={preferencesSection="Workspace"})
                HorizontalDivider()
                KageListItem("All settings","Runtime, automation, backup, language and diagnostics",Icons.Default.Tune,onClick={page="advanced"})
                KageListItem("About & updates","Version and signed update channel",Icons.Default.Info,onClick={page="about"})
            }
        } else item {TextButton(onClick={preferencesSection="Index"}) {Text("← Settings categories")}}
        if(preferencesSection=="Index") item {
            Text("QUICK ACCESS",style=MaterialTheme.typography.labelMedium)
            TextButton(onClick={model.showAgentSetup(state.agentKind.stableId)}) {Text("Open Agents")}
            KageListItem("Plugins","MCP grants and tools per agent",Icons.Default.Extension,onClick={page="plugins"})
        }
        if(preferencesSection=="Connection") item { SettingsSection("Connection", "Your server and access key") {
            OutlinedTextField(endpoint,{endpoint=it;saved=false},label={Text("Server URL")},singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
            OutlinedTextField(token,{token=it;saved=false},label={Text(if(settings.hasToken()) "Replace access key" else "Access key")},visualTransformation=PasswordVisualTransformation(),singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
        } }
        if(preferencesSection=="Connection") item { SettingsSection("Device", "The name shown to your server") {
            OutlinedTextField(name,{name=it;saved=false},label={Text("Device name")},singleLine=true,shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth())
            Button(onClick={settings.endpoint=endpoint;if(token.isNotBlank()) settings.saveToken(token);prefs.edit().putString("device-name",name.trim()).apply();token="";saved=true},modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control),shape=RoundedCornerShape(12.dp)) {Text(if(saved) "Changes saved" else "Save changes")}
        } }
        if(preferencesSection=="Appearance") item { SettingsSection("Appearance", "Choose how kage looks") {
            AppThemeMode.entries.forEach { mode ->
                Surface(onClick={model.setThemeMode(mode)},shape=RoundedCornerShape(12.dp),color=if(state.themeMode==mode) MaterialTheme.colorScheme.primary.copy(alpha=.08f) else MaterialTheme.colorScheme.surfaceContainerLow,modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal=12.dp).heightIn(min=KageSize.control),verticalAlignment=Alignment.CenterVertically) {
                        Text(mode.name.lowercase().replaceFirstChar {it.uppercase()},modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                        if(state.themeMode==mode) Icon(Icons.Default.Check,"Selected appearance",tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(KageSize.icon))
                    }
                }
            }
        } }
        if(preferencesSection=="Workspace") item { SettingsSection("Agents & models", "Coding agents and AI connection") {
            TextButton(onClick={model.showAgentSetup(state.agentKind.stableId)}) { Text("Open Agents") }
        } }
        if(preferencesSection=="Workspace") item { SettingsSection("Agent workspace", "Instructions and tools used on the next turn") {
            KageListItem("Skills","Browse, import and enable per agent",androidx.compose.material.icons.Icons.Default.AutoAwesome,onClick={page="skills"})
            KageListItem("Phone control","Android actions · agent consent and audit log",androidx.compose.material.icons.Icons.Default.PhoneAndroid,onClick={page="phone"})
            KageListItem("Owner instructions","Global AGENTS.md and USER.md · version history",androidx.compose.material.icons.Icons.Default.Description,onClick={page="instructions"})
            KageListItem("Plugins","MCP servers · tools and permissions per agent",androidx.compose.material.icons.Icons.Default.Extension,onClick={page="plugins"})
            KageListItem("All settings","Connections, automation, backup, runtime, language and diagnostics",androidx.compose.material.icons.Icons.Default.Tune,onClick={page="advanced"})
        } }
        item { SettingsSection("About", "kage · ${com.jarves.mh.BuildConfig.VERSION_NAME} (${com.jarves.mh.BuildConfig.VERSION_CODE})") {Text("A workspace that goes with you.",style=MaterialTheme.typography.bodyMedium)} }
    }
}

@Composable internal fun SettingsSection(title: String,subtitle: String,content: @Composable ColumnScope.()->Unit) {
    KageCard(Modifier.fillMaxWidth()) {
            Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics {heading()})
            Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant);content()
    }
}

@Composable internal fun RestoredSettings(state: AppUiState, model: MainViewModel, initialGroup:String="Connections", back: ()->Unit) {
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick=back,modifier=Modifier.statusBarsPadding()) {Text("Back to Settings")}
        SettingsScreen(
            state=state,initialGroup=initialGroup,onOpenAgents={model.showAgentSetup(state.agentKind.stableId)},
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
            onClearDebugUpdateManifestUrl=model::clearDebugUpdateManifestUrl,onCheckAppUpdate={model.checkForAppUpdate(force=true)},appUpdateCheckMessage=state.appUpdateCheckMessage,onRefreshDiagnostics=model::refreshDeveloperDiagnostics,
            onStopInactiveProcesses=model::stopInactiveDeveloperProcesses,onClearRuntimeCache=model::clearDeveloperRuntimeCache,
        )
    }
}
