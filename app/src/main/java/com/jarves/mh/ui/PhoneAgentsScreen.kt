package com.jarves.mh.ui

import androidx.compose.foundation.clickable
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

data class PhoneAgentRow(val id: String, val name: String, val description: String, val state: String)

val unavailablePhoneAgents = listOf(
    "Freebuff" to "Its runtime downloader did not complete in the ARM64 guest check.",
    "OpenCode" to "The ARM64 binary did not finish startup in the guest check.",
    "Kiro" to "A phone guest installer and inline login adapter have not been verified.",
    "Kilo" to "The ARM64 runtime crashed in the guest check.",
    "Clixad" to "Its headless mode only exposes read-only tools; full app tools are not verified.",
    "Clai" to "Guest startup and a coding session adapter have not been verified.",
    "Free-code" to "Its Python runtime and phone guest launcher have not been verified.",
    "AlphaCode" to "Its phone guest binary and session protocol have not been verified.",
    "Githook" to "No verified installer or executable is available.",
    "Mirror" to "No verified installer or executable is available.",
    "OB-1" to "No verified phone guest executable is available.",
    "Antigravity-CLI" to "No separate verified executable; use built-in Antigravity above.",
)

@Composable fun PhoneAgentsScreen(rows: List<PhoneAgentRow>, open: (String)->Unit) {
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Text("Agents",style=MaterialTheme.typography.headlineLarge) }
        items(rows,key={it.id}) { row ->
            Card(Modifier.fillMaxWidth().clickable { open(row.id) }) {
                Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(row.name,style=MaterialTheme.typography.titleLarge)
                    Text(row.description,style=MaterialTheme.typography.bodyMedium)
                    Text(row.state,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                }
            }
        }
        item { Text("Unavailable on this phone",style=MaterialTheme.typography.titleMedium) }
        items(unavailablePhoneAgents,key={"unavailable:${it.first}"}) { (name,reason) ->
            Column(Modifier.fillMaxWidth().padding(vertical=6.dp)) {
                Text("$name · Unavailable",style=MaterialTheme.typography.titleSmall)
                Text(reason,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable fun AgentSessionAccess(state: AppUiState, model: MainViewModel) {
    if(state.phoneAgentName==null) return
    var value by remember(state.phoneAgentName,state.phoneLoginLabel) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Text(state.phoneAgentName,style=MaterialTheme.typography.titleMedium)
        state.phoneSetupMessage?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
        if(state.phoneInstalling) LinearProgressIndicator(Modifier.fillMaxWidth())
        if((if(state.agentKind==com.jarves.mh.model.AgentKind.ANTIGRAVITY && state.guestAgentId==null) state.antigravityAuth.status!=com.jarves.mh.runtime.AntigravityAuthStatus.SIGNED_IN else state.phoneLoginNeeded) && !state.phoneInstalling) {
            if(state.agentKind==com.jarves.mh.model.AgentKind.ANTIGRAVITY && state.guestAgentId==null) {
                state.antigravityAuth.authorizationUrl?.let { url ->
                    val context=LocalContext.current
                    TextButton(onClick={context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)))}) { Text("Open Google sign-in") }
                }
                TextButton(onClick=model::startAntigravityLogin) { Text("Sign in with Google") }
            }
            OutlinedTextField(value,{value=it},label={Text(state.phoneLoginLabel)},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(enabled=value.isNotBlank(),onClick={model.saveAgentLogin(value);value=""}) { Text("Sign in") }
        }
    }
}

@Composable fun AppWideSettings(state: AppUiState, model: MainViewModel) {
    val context=LocalContext.current
    val settings=remember { PocketforgeSettings(context) }
    val prefs=remember {context.getSharedPreferences("app-wide",0)}
    var endpoint by remember { mutableStateOf(settings.endpoint) }
    var token by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(prefs.getString("device-name",android.os.Build.MODEL).orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text("Settings",style=MaterialTheme.typography.headlineLarge); Text("kage · ${com.jarves.mh.BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.bodySmall) }
        item { OutlinedTextField(endpoint,{endpoint=it;saved=false},label={Text("Server URL")},modifier=Modifier.fillMaxWidth()) }
        item { OutlinedTextField(token,{token=it;saved=false},label={Text(if(settings.hasToken()) "Replace access key" else "Access key")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth()) }
        item { OutlinedTextField(name,{name=it;saved=false},label={Text("Device name")},modifier=Modifier.fillMaxWidth()) }
        item { Button(onClick={settings.endpoint=endpoint;if(token.isNotBlank()) settings.saveToken(token);prefs.edit().putString("device-name",name.trim()).apply();token="";saved=true}) {Text("Save")}; if(saved) Text("Saved") }
        item { Text("Appearance",style=MaterialTheme.typography.titleLarge) }
        items(AppThemeMode.entries) { mode -> Row { RadioButton(state.themeMode==mode,{model.setThemeMode(mode)}); Text(mode.name.lowercase().replaceFirstChar {it.uppercase()}) } }
    }
}
