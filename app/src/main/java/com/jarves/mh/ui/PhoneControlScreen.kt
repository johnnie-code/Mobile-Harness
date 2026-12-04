package com.jarves.mh.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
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
import com.jarves.mh.phone.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PhoneConsentContent(request: PhoneConsent,decide: (PhoneDecision)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
        Text("Phone action needs permission",style=MaterialTheme.typography.titleLarge)
        Text("${request.actor.agent} · ${request.operation}",style=MaterialTheme.typography.titleMedium)
        Text("This acts on your phone. A session grant lasts only for this authenticated runtime process. Always applies to this agent and action until revoked in Settings → Phone control.",style=MaterialTheme.typography.bodyMedium)
        Text(request.arguments,modifier=Modifier.heightIn(max=KageSize.control*5).verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs),verticalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            Button(onClick={decide(PhoneDecision.ONCE)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Allow once")}
            OutlinedButton(enabled=request.actor.session!=null,onClick={decide(PhoneDecision.SESSION)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("This session")}
            OutlinedButton(onClick={decide(PhoneDecision.ALWAYS)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Always for this action")}
            TextButton(onClick={decide(PhoneDecision.DENY)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Deny")}
        }
        if(request.actor.session==null)Text("This connection has no authenticated runtime session. Allow once or always remains available.",style=MaterialTheme.typography.bodySmall)
    }
}
@Composable internal fun PhoneConsentOverlay() {
    val context=LocalContext.current;val gate=remember {PhoneControlGate.get(context)}
    val pending by gate.pending.collectAsState()
    pending.firstOrNull()?.let {request->KageSheet(onDismiss={gate.decide(request.id,PhoneDecision.DENY)}) {PhoneConsentContent(request) {gate.decide(request.id,it)}}}
}

@Composable internal fun PhoneControlScreen(back: ()->Unit) {
    val context=LocalContext.current;val gate=remember {PhoneControlGate.get(context)};val phone=remember {PhoneOperations(context)}
    var revision by remember {mutableIntStateOf(0)}
    var enabled by remember {mutableStateOf(gate.enabled)}
    var error by remember {mutableStateOf("")}
    var history by remember {mutableStateOf(false)}
    var archiveAudit by remember {mutableStateOf(false)}
    val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {revision++;error=if(it.values.any {!it})"Some Android permissions remain unavailable. Dialer/SMS composer fallback stays available; SMS reading needs an Android grant." else ""}
    val owner=context as? androidx.lifecycle.LifecycleOwner
    DisposableEffect(owner) {
        val observer=androidx.lifecycle.LifecycleEventObserver {_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME)revision++}
        owner?.lifecycle?.addObserver(observer);onDispose {owner?.lifecycle?.removeObserver(observer)}
    }
    fun settings(action: String) {runCatching {context.startActivity(Intent(action))}.onFailure {error="Android couldn’t open these settings. Open your system Settings manually, then return and tap Refresh status."}}
    BackHandler(onBack=back)
    Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(KageSpace.lg),verticalArrangement=Arrangement.spacedBy(KageSpace.md)) {
        TextButton(onClick=back,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Back to Settings")}
        WorkbenchHeading("Device access", "You stay in control.", "Review Android permissions, agent grants and recent actions.")
        Text("Free, local Android actions. Agents also need App tools enabled in Plugins. Android permissions, unlocked-screen restrictions and installed apps still apply.",style=MaterialTheme.typography.bodyMedium)
        SettingsSection("Agent access","Off by default. Each action asks you before first use; no permissions are approved automatically.") {
            Row {Text(if(enabled)"Phone API actions enabled" else "Phone actions off",Modifier.weight(1f));Switch(enabled,{value->runCatching {gate.enabled=value;enabled=value}.onFailure {error="Couldn’t save access. Try again."}})}
        }
        val status=remember(revision) {phone.status()}
        SettingsSection("Calls and SMS","Calls can use your dialer and SMS can use your messaging composer without direct-send permissions. Carrier charges may apply. Android or your installer may restrict SMS access.") {
            Text("● Calls: ${if(status.getBoolean("call"))"Direct calls allowed by Android" else "Dialer fallback"}")
            Text("● SMS: ${if(status.getBoolean("sendSms"))"Direct submission allowed" else "Composer fallback"}")
            Text("● SMS inbox: ${if(status.getBoolean("readSms"))"Android access granted" else "Not granted"}")
            OutlinedButton(onClick={permissions.launch(arrayOf(Manifest.permission.CALL_PHONE,Manifest.permission.SEND_SMS,Manifest.permission.READ_SMS))},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Request Android permissions")}
            TextButton(onClick={runCatching {context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:${context.packageName}")))}.onFailure {error="Open Android Settings → Apps → kage → Permissions, then return and refresh."}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("App permission settings")}
        }
        SettingsSection("Screen control","Accessibility can inspect foreground content, tap and capture screenshots. Password text and secure windows stay protected by Android. Some sideloaded installs require App info → menu → Allow restricted settings before Android permits enabling this service.") {
            Text("● Accessibility: ${if(status.getBoolean("accessibilityConnected"))"Connected" else "Not connected"}")
            OutlinedButton(onClick={settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open Accessibility settings")}
        }
        SettingsSection("Notifications","Reads currently active notifications only after you enable Android notification access and approve the agent action.") {
            Text("● Notification access: ${if(status.getBoolean("notificationsConnected"))"Connected" else "Not connected"}")
            OutlinedButton(onClick={settings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open notification access")}
        }
        PhoneAdbSection()
        SettingsSection("Remembered agent grants","Revoking removes both always and session grants for this agent/action. One-time approvals are consumed by their request.") {
            val grants=remember(revision) {gate.grants()}
            if(grants.isEmpty())Text("No remembered grants.")
            grants.forEach {(agent,operation)->KageListItem("$agent · $operation",subtitle="Remembered permission · tap to revoke",onClick={gate.revoke(agent,operation);revision++})}
            if(grants.isNotEmpty())Text("Tap a grant to revoke it.",style=MaterialTheme.typography.bodySmall)
        }
        SettingsSection("Audit log","Last 200 action outcomes stored privately on this phone. Message bodies, notification text, screenshots and phone numbers are not logged. Submitted does not mean a call or message was completed.") {
            val rows=remember(revision) {gate.history()}
            if(gate.auditError) {
                Text("The audit needs attention. Check the phone’s actual state before retrying any action. New actions stop if authorization cannot be logged.",color=MaterialTheme.colorScheme.error)
                TextButton(onClick={archiveAudit=true},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Archive audit and start a new log")}
            }
            TextButton(onClick={history=!history;revision++},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(history)"Hide recent actions" else "Show recent actions")}
            if(history) {
                if(rows.length()==0)Text("No recorded phone actions.")
                for(i in rows.length()-1 downTo 0) {val row=rows.getJSONObject(i);Text("${java.util.Date(row.getLong("at"))} · ${row.getString("agent")} · ${row.getString("operation")} · ${row.getString("outcome")}",style=MaterialTheme.typography.bodySmall)}
            }
        }
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        OutlinedButton(onClick={revision++;error=""},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Refresh status")}
    }
    if(archiveAudit)AlertDialog(onDismissRequest={archiveAudit=false},title={Text("Archive the phone audit?")},text={Text("The existing files remain private in an archive. A new audit starts with the next action. This does not repeat, undo or confirm any phone action.")},confirmButton={TextButton(onClick={runCatching {gate.archiveAudit()}.onSuccess {archiveAudit=false;revision++}.onFailure {error="Couldn’t archive the audit. Free storage and retry; current files are retained."}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Archive audit")}},dismissButton={TextButton(onClick={archiveAudit=false},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Keep current log")}})

}


@Composable private fun PhoneAdbSection() {
    val context=LocalContext.current;val adb=remember {PhoneAdb(context)};val scope=rememberCoroutineScope()
    var operation by remember {mutableStateOf("")};var error by remember {mutableStateOf("")};var output by remember {mutableStateOf("")};var details by remember {mutableStateOf("")};var showDetails by remember {mutableStateOf(false)}
    var pairingEndpoint by remember {mutableStateOf("")};var code by remember {mutableStateOf("")};var debugEndpoint by remember {mutableStateOf("")}
    var job by remember {mutableStateOf<kotlinx.coroutines.Job?>(null)}
    fun run(label: String,action: suspend ()->String) {
        if(operation.isNotBlank())return
        operation=label;error="";details="";showDetails=false
        job=scope.launch {
            try {output=action()}
            catch(e: kotlinx.coroutines.CancellationException) {error="ADB action cancelled. Refresh connected devices before retrying; Android may have completed an in-flight request.";throw e}
            catch(e: Exception) {error="Couldn’t complete this ADB action. Check your connection, Android’s current address/ports and pairing code, then retry the action above.";details=e.message.orEmpty().take(2400)}
            finally {operation="";code=""}
        }
    }
    SettingsSection("Wi-Fi ADB","A one-time verified download provides native ADB 34.0.0 for ARM64 Android 12L+. Uses a private app socket and app-owned pairing keys. Android’s pairing grant is separate from agent consent. No root is required.") {
        Text("On Android, enable Developer options → Wireless debugging. Open Pair device with pairing code; enter its address and code below. Then connect using the main Wireless debugging address/port. The two ports differ and can change.",style=MaterialTheme.typography.bodySmall)
        Text("Cards govern phone API calls. Agents with general terminal access can operate already-paired targets outside these cards; these permissions do not sandbox arbitrary shell access.",style=MaterialTheme.typography.bodySmall)
        if(operation.isNotBlank()) {Text(operation);LinearProgressIndicator(Modifier.fillMaxWidth());TextButton(onClick={job?.cancel()},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Cancel ADB action")}}
        OutlinedButton(enabled=operation.isBlank(),onClick={run("Checking / installing ADB…") {adb.install {operation=it}}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Check / install ADB")}
        TextButton(enabled=operation.isBlank(),onClick={runCatching {context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))}.onFailure {error="Open Android Settings → Developer options manually, then return here."}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open Developer options")}
        OutlinedTextField(pairingEndpoint,{pairingEndpoint=it},label={Text("Pairing address · host:port")},enabled=operation.isBlank(),singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(code,{code=it.filter(Char::isDigit).take(6)},label={Text("Current Android pairing code")},enabled=operation.isBlank(),singleLine=true,
            visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth())
        OutlinedButton(enabled=operation.isBlank() && pairingEndpoint.isNotBlank() && code.length==6,onClick={val secret=code;run("Pairing with Android…") {adb.pair(pairingEndpoint,secret)}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Pair with Android")}
        OutlinedTextField(debugEndpoint,{debugEndpoint=it},label={Text("Debugging address · host:port")},enabled=operation.isBlank(),singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedButton(enabled=operation.isBlank() && debugEndpoint.isNotBlank(),onClick={run("Connecting ADB…") {adb.connect(debugEndpoint)}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Connect ADB")}
        TextButton(enabled=operation.isBlank(),onClick={run("Reading connected devices…") {adb.devices()}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Refresh connected devices")}
        TextButton(enabled=operation.isBlank(),onClick={run("Disconnecting ADB…") {adb.disconnect()}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Disconnect ADB")}
        TextButton(enabled=operation.isBlank(),onClick={run("Stopping ADB server…") {adb.stopServer()}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Stop ADB server")}
        Text("To revoke Android pairing itself, forget this client in Wireless debugging. Disconnect/Stop does not erase pairing keys. Pairing codes stay in memory only and are cleared after each action.",style=MaterialTheme.typography.bodySmall)
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        if(details.isNotBlank())TextButton(onClick={showDetails=!showDetails},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(showDetails)"Hide ADB details" else "Show ADB details")}
        if(showDetails)Text(details,style=MaterialTheme.typography.bodySmall)
        if(output.isNotBlank())androidx.compose.foundation.text.selection.SelectionContainer {Text(output.takeLast(16000),style=MaterialTheme.typography.bodySmall)}
    }
}
