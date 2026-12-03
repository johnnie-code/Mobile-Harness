package com.jarves.mh.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jarves.mh.network.*
import com.jarves.mh.runtime.*

@Composable
internal fun SetupDiagnostics(message: String) {
    val clipboard = LocalClipboardManager.current
    Surface(shape=MaterialTheme.shapes.medium, color=MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(message, style=MaterialTheme.typography.bodyMedium)
            TextButton(onClick={clipboard.setText(AnnotatedString(message))}, modifier=Modifier.heightIn(min=48.dp)) {Text("Copy diagnostics")}
        }
    }
}

@Composable
internal fun GoogleAccountSetup(auth: AntigravityAuthState, installed: Boolean, installing: Boolean,
    start: ()->Unit, submit: (String)->Unit, cancel: ()->Unit, logout: ()->Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val busy = auth.status in setOf(AntigravityAuthStatus.STARTING, AntigravityAuthStatus.COMPLETING)
    fun openBrowser(url: String) {
        error = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.exceptionOrNull()?.let {
            "No browser could open Google sign-in. Install a browser, or copy the link and open it on another device."
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Google account", style=MaterialTheme.typography.titleLarge)
            Text("Sign in through Google's official Antigravity CLI. Your Google password stays in the browser.", style=MaterialTheme.typography.bodyMedium)
            if(auth.status == AntigravityAuthStatus.SIGNED_IN) {
                Text(auth.accountEmail ?: "Google account connected", style=MaterialTheme.typography.titleMedium)
                TextButton(onClick=logout,modifier=Modifier.heightIn(min=48.dp)) {Text("Sign out")}
            } else {
                if(busy || installing) {LinearProgressIndicator(Modifier.fillMaxWidth());Text(if(installing) "Preparing Antigravity on this phone…" else auth.message ?: "Starting Google sign-in…")}
                else if(auth.status != AntigravityAuthStatus.AWAITING_CODE) {
                    Button(onClick=start,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text(if(installed) "Sign in with Google" else "Install and sign in with Google")}
                }
                auth.authorizationUrl?.let { url ->
                    Text("1 · Sign in in your browser",style=MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick={openBrowser(url)},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("Open Google sign-in")}
                    TextButton(onClick={clipboard.setText(AnnotatedString(url))},modifier=Modifier.heightIn(min=48.dp)) {Text("Copy sign-in link")}
                    Text("2 · Paste the code shown by Google",style=MaterialTheme.typography.titleMedium)
                    OutlinedTextField(code,{code=it;error=null},label={Text("One-time authorization code")},singleLine=true,
                        enabled=auth.status==AntigravityAuthStatus.AWAITING_CODE,visualTransformation=PasswordVisualTransformation(),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,imeAction=ImeAction.Done),modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={code=clipboard.getText()?.text.orEmpty();error=null},enabled=!busy,modifier=Modifier.heightIn(min=48.dp)) {Text("Paste code from clipboard")}
                    Button(onClick={runCatching {submit(code)}.onSuccess {code=""}.onFailure {error=it.message}},
                        enabled=code.isNotBlank() && auth.status==AntigravityAuthStatus.AWAITING_CODE,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("Complete sign-in")}
                }
                if(auth.status in setOf(AntigravityAuthStatus.STARTING,AntigravityAuthStatus.AWAITING_CODE,AntigravityAuthStatus.COMPLETING)) {
                    TextButton(onClick={code="";cancel()},modifier=Modifier.heightIn(min=48.dp)) {Text("Cancel sign-in")}
                }
                if(!busy) auth.message?.let {Text(it,style=MaterialTheme.typography.bodyMedium)}
            }
            error?.let {SetupDiagnostics(it)}
        }
    }
}

@Composable
internal fun SetupModelChoice(value: String, required: Boolean, enabled: Boolean, change: (String)->Unit,
    discover: suspend ()->ModelDiscoveryResult) {
    var open by remember {mutableStateOf(false)}
    var advanced by remember {mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(value.ifBlank {if(required) "Choose a model" else "Account default"},style=MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick={open=true},enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("Browse models")}
        if(!required && value.isNotBlank()) TextButton(onClick={change("")},modifier=Modifier.heightIn(min=48.dp)) {Text("Use account default")}
        TextButton(onClick={advanced=!advanced},modifier=Modifier.heightIn(min=48.dp)) {Text("Advanced: enter model id")}
        if(advanced) OutlinedTextField(value,change,enabled=enabled,singleLine=true,label={Text("Model id")},
            supportingText={Text("Only use an ID supported by this account. Test connection before starting a task.")},
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),modifier=Modifier.fillMaxWidth())
    }
    if(open) SetupModelPicker(discover,onDismiss={open=false},onSelect={change(it.id);open=false})
}

@Composable
internal fun SetupModelPicker(discover: suspend ()->ModelDiscoveryResult, onDismiss: ()->Unit, onSelect: (DiscoveredModel)->Unit) {
    var query by remember {mutableStateOf("")}
    var refresh by remember {mutableIntStateOf(0)}
    var loading by remember {mutableStateOf(true)}
    var result by remember {mutableStateOf<ModelDiscoveryResult?>(null)}
    LaunchedEffect(refresh) {
        loading=true
        try { result=discover() }
        catch(error: kotlinx.coroutines.CancellationException) {throw error}
        catch(error: Exception) {result=ModelDiscoveryResult.Failure("Could not load models. Check the provider and retry.")}
        finally {loading=false}
    }
    val pickerHeight=(LocalConfiguration.current.screenHeightDp * .85f).dp
    Dialog(onDismissRequest=onDismiss, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(shape=MaterialTheme.shapes.large,modifier=Modifier.width((LocalConfiguration.current.screenWidthDp - 32).dp).height(pickerHeight)) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Choose a model",style=MaterialTheme.typography.headlineSmall)
                Text("Live catalog from this account. Only provider-reported specifications are shown.",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(query,{query=it},singleLine=true,label={Text("Search names or model ids")},modifier=Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={refresh++},enabled=!loading,modifier=Modifier.heightIn(min=48.dp)) {Text("Refresh")}
                    TextButton(onClick=onDismiss,modifier=Modifier.heightIn(min=48.dp)) {Text("Close")}
                }
                if(loading) {
                    Text("Loading available models…",style=MaterialTheme.typography.bodyMedium)
                    repeat(3) { Surface(color=MaterialTheme.colorScheme.surfaceContainerHigh,shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().height(64.dp)) {} }
                }
                else when(val current=result) {
                    is ModelDiscoveryResult.Failure -> {
                        SetupDiagnostics(listOfNotNull(current.message,current.providerMessage).joinToString("\n"))
                        Button(onClick={refresh++},modifier=Modifier.heightIn(min=48.dp)) {Text("Retry")}
                    }
                    is ModelDiscoveryResult.Success -> {
                        val matches=filterModels(current.models,query)
                        Text("${matches.size} models · ${current.endpoint}",style=MaterialTheme.typography.labelSmall)
                        if(matches.isEmpty()) Text(if(current.models.isEmpty()) "No models returned. Check this account's access and refresh." else "No matching models. Try another search.")
                        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            items(matches,key={it.id}) {item ->
                                Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier=Modifier.fillMaxWidth().clickable {onSelect(item)}) {
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                        Text(item.displayName,style=MaterialTheme.typography.titleMedium)
                                        Text(item.id,style=MaterialTheme.typography.bodySmall)
                                        if(item.details.isNotBlank()) Text(item.details,style=MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    null -> Unit
                }
            }
        }
    }
}
