package com.jarves.mh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.jarves.mh.network.ConnectionValidation
import com.jarves.mh.runtime.AntigravityAuthStatus
import androidx.compose.ui.text.input.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jarves.mh.model.*
import kotlinx.coroutines.launch

@Composable
fun AgentSetupRoute(id: String, state: AppUiState, model: MainViewModel) {
    
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var testing by remember(id) { mutableStateOf(false) }
    var testResult by remember(id) { mutableStateOf<String?>(null) }
    var pendingGoogleLogin by remember(id) { mutableStateOf(false) }
    val installed=state.installedAgentVersions.containsKey(AgentKind.ANTIGRAVITY)
    LaunchedEffect(pendingGoogleLogin, installed, state.agentInstalling, state.phoneInstalling, state.phoneSetupFailed) {
        if(pendingGoogleLogin && installed && state.agentInstalling==null && !state.phoneInstalling) {
            pendingGoogleLogin=false; model.startAntigravityLogin()
        }
    }
    var saving by remember(id) {mutableStateOf(false)}
    var saved by remember(id) {mutableStateOf(false)}
    var error by remember(id) {mutableStateOf<String?>(null)}
    // Secrets stay in memory; never serialize them into saved instance state.
    var values by remember(id) {mutableStateOf(model.agentSetupValues(id))}
    LaunchedEffect(state.antigravityAuth.status) {
        if(id==AgentKind.ANTIGRAVITY.stableId) values=values+("account" to model.agentSetupValues(id)["account"].orEmpty())
    }
    val schema=model.agentSetupSchema(id,values["provider"])
    BackHandler {if(!saving) model.dismissAgentSetup()}
    AgentSetupForm(schema,values,saving,saved,error,
        onChange={key,value ->
            saved=false;error=null;testResult=null
            values=if(key=="provider") {
                val provider=ProviderKind.valueOf(value)
                values + mapOf("provider" to value,"url" to provider.defaultBaseUrl,"model" to provider.defaultModel,
                    "protocol" to defaultDshApiForProvider(provider),"secret" to model.getSavedApiKey(provider))
            } else values+(key to value)
        },
        onBack=model::dismissAgentSetup,
        onSave={scope.launch {
            saving=true;error=null
            try {model.saveAgentSetup(id,values);saved=true}
            catch(e: kotlinx.coroutines.CancellationException) {throw e}
            catch(e: Exception) {error="Couldn’t save setup. " + e.message.orEmpty().let {if(values["secret"].isNullOrBlank()) it else it.replace(values.getValue("secret"), "[redacted]")}.take(240)}
            finally {saving=false}
        }},
        fieldContent={field ->
            when(field.id) {
                "account" -> {GoogleAccountSetup(state.antigravityAuth,installed,state.agentInstalling!=null || state.phoneInstalling,
                    start={if(installed) model.startAntigravityLogin() else {pendingGoogleLogin=true;model.openAgent(id)}},
                    submit=model::submitSetupAntigravityCode,cancel={pendingGoogleLogin=false;model.cancelAntigravityLogin()},logout=model::logoutAntigravity);true}
                "model" -> {SetupModelChoice(values["model"].orEmpty(),field.required,!saving && !testing,
                    change={values=values+("model" to it);saved=false;testResult=null},
                    discover={model.discoverSetupModels(id,values)});true}
                else -> false
            }
        },
        access={
            val selected=(state.guestAgentId ?: state.agentKind.stableId)==id
            Text("Runtime & connection",style=MaterialTheme.typography.titleMedium)
            Text(if(id=="free-code") "No key required. The CLI still needs installation and network access." else "Installation and a real model reply are checked separately from saving your configuration.",style=MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick={model.openAgent(id)},enabled=!state.phoneInstalling && state.agentInstalling==null && !testing,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("Prepare runtime / retry installation")}
            if(selected) AgentSessionAccess(state,model,includeCredentials=false)
            Text("Test sends a small request using the entries above; provider usage charges may apply. It does not save your entries.",style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick={scope.launch {
                testing=true;testResult=null
                try {
                    testResult=when(val result=model.testAgentSetup(id,values)) {
                        is ConnectionValidation.Success -> result.message
                        is ConnectionValidation.Failure -> listOfNotNull(result.message,result.providerMessage).joinToString("\n")
                    }
                } finally {testing=false}
            }},enabled=!testing && !saving && schema.errors(values).isEmpty(),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                Text(if(testing) "Testing connection…" else "Test connection")
            }
            if(testing) LinearProgressIndicator(Modifier.fillMaxWidth())
            testResult?.let {SetupDiagnostics("$id · " + values["model"].orEmpty() + "\n" + it)}
            if(saved) TextButton(onClick={model.dismissAgentSetup()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("Continue to workspace")}
        })
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AgentSetupForm(schema: AgentSetupSchema, values: Map<String,String>, saving: Boolean=false, saved: Boolean=false, error: String?=null,
    onChange: (String,String)->Unit, onBack: ()->Unit, onSave: ()->Unit, access: @Composable ()->Unit={}, fieldContent: @Composable (SetupField)->Boolean={false}) {
    val errors=schema.errors(values)
    val formScope=rememberCoroutineScope()
    val targets=remember(schema.fields) {schema.fields.associate {it.id to BringIntoViewRequester()}}
    var showAdvanced by remember {mutableStateOf(false)}
    Scaffold(modifier=Modifier.fillMaxSize().imePadding(),topBar={
        TopAppBar(title={Text("Agent setup")},navigationIcon={IconButton(onClick=onBack,enabled=!saving) {Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back to agents")}})
    },bottomBar={
        Surface(tonalElevation=3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(error!=null) Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
                if(saved) Text("Configuration saved. Runtime installation and account access are checked separately.",style=MaterialTheme.typography.bodySmall)
                Button(onClick=onSave,enabled=errors.isEmpty() && !saving && !saved,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {
                    if(saving) {CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp);Spacer(Modifier.width(8.dp))}
                    Text(if(saving) "Saving…" else if(saved) "Saved" else "Save and use agent")
                }
            }
        }
    }) {padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                KageAgentMark(schema.id,48)
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(schema.title,style=MaterialTheme.typography.headlineSmall)
                    Text(schema.description,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(shape=MaterialTheme.shapes.medium,color=if(errors.isEmpty()) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(if(errors.isEmpty()) if(schema.fields.isEmpty()) "Ready" else "Configuration complete" else "Needs setup · ${errors.size} ${if(errors.size==1) "item" else "items"}",style=MaterialTheme.typography.titleMedium)
                    if(errors.isEmpty()) Text("Save to select this agent and check its runtime.",style=MaterialTheme.typography.bodyMedium)
                    else schema.fields.filter {it.id in errors}.forEach { field ->
                        TextButton(onClick={showAdvanced=true;formScope.launch { kotlinx.coroutines.delay(100);targets[field.id]?.bringIntoView() }},modifier=Modifier.heightIn(min=48.dp)) {Text(errors.getValue(field.id))}
                    }
                }
            }
            Text(agentSetupInstructions(schema.id),style=MaterialTheme.typography.bodyMedium)
            schema.fields.groupBy {it.section}.forEach { (section,fields) ->
                if(section=="Advanced") TextButton(onClick={showAdvanced=!showAdvanced},modifier=Modifier.heightIn(min=48.dp)) {Text("Advanced connection settings")}
                else Text(section,style=MaterialTheme.typography.titleMedium)
                if(section!="Advanced" || showAdvanced) fields.forEach { field ->
                    Column(Modifier.fillMaxWidth().bringIntoViewRequester(targets.getValue(field.id)),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(!fieldContent(field)) {
                        SetupFieldInput(field,values[field.id].orEmpty(),errors[field.id],!saving,field.id==schema.fields.lastOrNull()?.id) {onChange(field.id,it)}
                        if(field.type==SetupFieldType.SECRET) CredentialActions(schema.id,values["provider"]) {onChange(field.id,it)}
                    }
                    }
                }
            }
            if(schema.fields.isEmpty()) Text("No account credentials are required. Save to prepare this agent's runtime.",style=MaterialTheme.typography.bodyMedium)
            access()
        }
    }
}

@Composable
private fun SetupFieldInput(field: SetupField,value: String,error: String?,enabled: Boolean,last: Boolean,change: (String)->Unit) {
    var visible by remember(field.id) {mutableStateOf(false)}
    var expanded by remember(field.id) {mutableStateOf(false)}
    if(field.id=="account") {Text(if(value.isBlank()) "Google account required" else "Google account connected",style=MaterialTheme.typography.bodyMedium);return}
    if(field.type==SetupFieldType.SELECT) {
        Box {
            OutlinedButton(onClick={expanded=true},enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text("${field.label}: ${if(field.id=="provider") runCatching {ProviderKind.valueOf(value).title}.getOrDefault("Choose") else value.ifBlank {"Choose"}}")}
            DropdownMenu(expanded,onDismissRequest={expanded=false}) {field.options.forEach {option -> DropdownMenuItem(text={Text(if(field.id=="provider") ProviderKind.valueOf(option).title else option)},onClick={change(option);expanded=false})}}
        }
        Text(error ?: field.help,color=if(error==null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
    } else if(field.type==SetupFieldType.TOGGLE) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {Text(field.label);Switch(value=="true",{change(it.toString())},enabled=enabled)}
    } else {
        OutlinedTextField(value,change,enabled=enabled,singleLine=true,label={Text(field.label+if(field.required) " *" else "")},
            isError=error!=null && value.isNotEmpty(),supportingText={Text(if(value.isNotEmpty() && error!=null) error else field.help)},
            visualTransformation=if(field.type==SetupFieldType.SECRET && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon=if(field.type==SetupFieldType.SECRET) {{IconButton(onClick={visible=!visible}) {Icon(if(visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,if(visible) "Hide credential" else "Show credential")}}} else null,
            keyboardOptions=KeyboardOptions(keyboardType=when(field.type) {SetupFieldType.SECRET->KeyboardType.Password;SetupFieldType.URL->KeyboardType.Uri;SetupFieldType.NUMBER->KeyboardType.Decimal;else->KeyboardType.Text},imeAction=if(last) ImeAction.Done else ImeAction.Next),
            modifier=Modifier.fillMaxWidth())
    }
}

@Preview(showBackground=true)
@Composable private fun EmptyAgentSetupPreview() {MaterialTheme {AgentSetupForm(agentSetupSchema("pi","Pi","Local coding agent","Anthropic API key"),emptyMap(),onChange={_,_->},onBack={},onSave={})}}
@Preview(showBackground=true,uiMode=android.content.res.Configuration.UI_MODE_NIGHT_YES,fontScale=1.3f)
@Composable private fun InvalidAgentSetupPreview() {MaterialTheme(colorScheme=darkColorScheme()) {AgentSetupForm(agentSetupSchema("claude-code","Claude Code","Coding sessions"),mapOf("url" to "invalid"),error="Couldn’t save. Try again.",onChange={_,_->},onBack={},onSave={})}}
@Preview(showBackground=true)
@Composable private fun SavingAgentSetupPreview() {MaterialTheme {AgentSetupForm(agentSetupSchema("free-code","Free-code","Local coding",requiresKey=false),emptyMap(),saving=true,onChange={_,_->},onBack={},onSave={})}}
@Preview(showBackground=true)
@Composable private fun SavedAgentSetupPreview() {MaterialTheme {AgentSetupForm(agentSetupSchema("pi","Pi","Local coding agent","Anthropic API key"),mapOf("secret" to "example","model" to "claude-sonnet-4-6"),saved=true,onChange={_,_->},onBack={},onSave={})}}

@Composable
private fun CredentialActions(id: String, provider: String?, paste: (String)->Unit) {
    val clipboard=LocalClipboardManager.current
    val context=LocalContext.current
    var error by remember {mutableStateOf<String?>(null)}
    val url=when {
        id=="copilot" -> "https://github.com/settings/personal-access-tokens"
        id=="kiro" -> "https://app.kiro.dev/"
        provider==ProviderKind.LLM_ROUTER.name -> "https://openrouter.ai/settings/keys"
        provider==ProviderKind.DEEPSEEK.name -> "https://platform.deepseek.com/api_keys"
        provider==ProviderKind.KIMI.name -> "https://platform.moonshot.ai/console/api-keys"
        provider==ProviderKind.NVIDIA_NIM.name -> "https://build.nvidia.com/"
        provider==ProviderKind.CUSTOM.name -> null
        provider==ProviderKind.CLAUDE.name -> "https://code.claude.com/docs/en/authentication"
        else -> "https://console.anthropic.com/settings/keys"
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        TextButton(onClick={paste(clipboard.getText()?.text.orEmpty().trim())},modifier=Modifier.heightIn(min=48.dp)) {Text("Paste credential")}
        if(url!=null) TextButton(onClick={runCatching {context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)))}.onFailure {error="No browser available. Open $url in a browser to continue."}},modifier=Modifier.heightIn(min=48.dp)) {Text(if(provider==ProviderKind.CLAUDE.name) "Get subscription token" else "Get a key")}
    }
    error?.let {SetupDiagnostics(it)}
}
