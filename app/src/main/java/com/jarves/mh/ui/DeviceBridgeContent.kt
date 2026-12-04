package com.jarves.mh.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier

import android.app.Application
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import com.jarves.mh.pocketforge.PhoneProjectHost
import org.json.JSONObject
import com.jarves.mh.capabilities.capability

@Composable fun DeviceBridgeContent(c: Connection,http: IntegrationClient,busy: Boolean,run: (suspend () -> String) -> Unit) {
    val context=LocalContext.current
    val model=remember {PhoneProjectHost.get(context.applicationContext as Application)}
    var target by remember(c.id) {mutableStateOf(c.model)}
    var command by remember(c.id) {mutableStateOf("uname -a")}
    var payload by remember(c.id) {mutableStateOf("{\"operation\":\"commands.run\",\"command\":\"uname -a\"}")}
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Device workspace", "Connect another machine", "Inspect remote bridge access before running commands.")
    Text("Remote REST bridge contract: GET /health and POST /execute with JSON operation. Requires a reachable compatible bridge server; this app does not install that server. HTTPS token uses Connections vault.")
    OutlinedTextField(payload,{payload=it},label={Text("Remote bridge operation JSON")})
    TextButton(enabled=!busy && c.enabled,onClick={run {http.request(c,"/health").toString()}}) {Text("Test remote bridge")}
    TextButton(enabled=!busy && c.enabled,onClick={run {http.request(c,"/execute","POST",JSONObject(payload)).toString()}}) {Text("Execute remote bridge operation")}
    Text("Native adb / SSH: requires an installed runtime, an open project and adb/ssh binaries. Wireless adb must already be paired; SSH must have trusted host keys and authentication configured in the native terminal. No passwords or private keys are entered here. Commands may modify the target; builds/tests/file operations run as explicit commands.")
    OutlinedTextField(target,{target=it},label={Text("adb serial or SSH user@host")})
    OutlinedTextField(command,{command=it},label={Text("Remote shell command")})
    fun quote(value: String)="'"+value.replace("'","'\\''")+"'"
    fun native(cmd: String) {run {
        check(!com.jarves.mh.pocketforge.PocketforgeWorkerService.isRunning.value) {"Stop worker before bridge commands"}
        val project=model.state.value.activeProject ?: error("Open a native project")
        model.executePhoneProject(JSONObject().put("operation","terminal").put("projectId",project.id).put("command",cmd).put("timeoutMs",60000)).toString()
    }}
    TextButton(enabled=!busy && c.enabled,onClick={native("adb devices -l")}) {Text("List reachable adb devices")}
    TextButton(enabled=!busy && c.enabled && target.isNotBlank(),onClick={run { val p=model.state.value.activeProject ?: error("Open a native project"); capability(context,"device.adb",JSONObject().put("projectId",p.id).put("target",target).put("command",command)).toString() }}) {Text("Run adb shell command")}
    TextButton(enabled=!busy && c.enabled && target.matches(Regex("[A-Za-z0-9_.@:-]+")) && !target.startsWith("-"),onClick={run { val p=model.state.value.activeProject ?: error("Open a native project"); capability(context,"device.ssh",JSONObject().put("projectId",p.id).put("target",target).put("command",command)).toString() }}) {Text("Run SSH command")}
    TextButton(enabled=!busy && c.enabled && target.matches(Regex("[A-Za-z0-9_.@:-]+")) && !target.startsWith("-"),onClick={native("ssh -o BatchMode=yes -o StrictHostKeyChecking=yes -- ${quote(target)} 'printf bridge-ok'")}) {Text("Test SSH connection")}
    }
}
