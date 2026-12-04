package com.jarves.mh.cloudpc

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jarves.mh.data.ApiKeyVault
import com.jarves.mh.pocketforge.DeviceLedger
import com.jarves.mh.pocketforge.PocketforgeSettings
import com.jcraft.jsch.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

internal data class PcSshState(val connection: String="Disconnected",val output: String="",val keys: List<JSONObject> = emptyList(),val fingerprint: String="",val error: String="")
internal class CloudPcSshModel(app: Application): AndroidViewModel(app) {
    private val settings=PocketforgeSettings(app)
    private val api=CloudPcClient({settings.endpoint},{settings.token()})
    private val vault=ApiKeyVault(app)
    private val mutable=MutableStateFlow(PcSshState()); val state=mutable.asStateFlow()
    private val lock=Any()
    private fun update(block: (PcSshState)->PcSshState) { synchronized(lock) { mutable.value=block(mutable.value) } }
    private val identityId="connection:cloudpc-ssh-identity:"+scopeId(settings.endpoint)
    private var session: Session?=null; private var channel: ChannelShell?=null
    private var client: JSch?=null; private var task: Job?=null
    private var approval: CompletableFuture<Boolean>?=null
    private fun run(block: suspend ()->Unit)=viewModelScope.launch(Dispatchers.IO) {
        try { update { it.copy(error="") }; block() }
        catch(e: CancellationException) { throw e }
        catch(e: Exception) { update { it.copy(error=e.message?.take(300) ?: "SSH operation failed") } }
    }
    fun listKeys()=run {
        val rows=api.sshKeys().getJSONArray("keys")
        update { it.copy(keys=(0 until rows.length()).map { i -> rows.getJSONObject(i) }) }
    }
    fun authorize()=run {
        val identity=vault.get(identityId)?.let { PcSshIdentity.decode(it) } ?: PcSshIdentity.generate().also { vault.put(identityId,it.encoded()) }
        try { api.sshKeys("POST",JSONObject().put("name","kage phone").put("public_key",identity.publicKey)); listKeys() }
        finally { identity.privateKey.fill(0) }
    }
    fun revoke(id: String)=run { api.sshKeys("DELETE",id=id); listKeys() }
    fun approve(trusted: Boolean) { approval?.complete(trusted); update { it.copy(fingerprint="") } }
    fun connect(machineId: String,user: String) {
        if(task?.isActive==true) return
        task=run {
            val encoded=vault.get(identityId) ?: error("Generate and authorize this phone's public key first")
            val identity=PcSshIdentity.decode(encoded)
            val pinId="connection:cloudpc-ssh-host:"+scopeId(settings.endpoint+"/"+machineId)
            val ssh=JSch(); client=ssh
            try {
                update { it.copy(connection="Connecting through Cloud PC tunnel") }
                ssh.addIdentity("kage",identity.privateKey,null,null)
                ssh.setHostKeyRepository(PcHostKeys({vault.get(pinId)},{vault.put(pinId,it)},{fingerprint ->
                    val pending=CompletableFuture<Boolean>(); approval=pending
                    update { it.copy(fingerprint=fingerprint) }
                    try { pending.get(90,TimeUnit.SECONDS) } finally { approval=null; update { it.copy(fingerprint="") } }
                }))
                val tunnelId=DeviceLedger.at(getApplication<Application>().filesDir).cloudPcSessionId("ssh")
                val s=ssh.getSession(user.ifBlank { "cloudpc" },"cloudpc-tunnel",22); session=s
                s.setProxy(api.sshTunnel(tunnelId)); s.setConfig("PreferredAuthentications","publickey")
                s.setConfig("StrictHostKeyChecking","yes"); s.serverAliveInterval=15000; s.serverAliveCountMax=2
                s.connect(15000)
                val c=s.openChannel("shell") as ChannelShell; channel=c
                c.setPtyType("xterm-256color",80,24,0,0)
                val input=c.inputStream; c.connect(15000)
                update { it.copy(connection="SSH connected · key authentication · host pinned") }
                val buffer=ByteArray(8192)
                input.reader(Charsets.UTF_8).use { reader ->
                    val chars=CharArray(buffer.size)
                    while(currentCoroutineContext().isActive) {
                        val count=reader.read(chars); if(count<0) break
                        val text=String(chars,0,count)
                        update { it.copy(output=(it.output+text).takeLast(262144)) }
                    }
                }
            } finally {
                identity.privateKey.fill(0); channel?.disconnect(); session?.disconnect(); ssh.removeAllIdentity()
                channel=null; session=null; client=null; update { it.copy(connection="Disconnected") }
            }
        }
    }
    fun send(text: String)=run { val c=channel ?: error("Connect SSH first"); c.outputStream.write(text.toByteArray()); c.outputStream.flush() }
    fun detach() { approval?.complete(false); channel?.disconnect(); session?.disconnect(); task?.cancel(); task=null; client?.removeAllIdentity(); update { it.copy(connection="Disconnected") } }
    override fun onCleared() { detach() }
    companion object {
        private fun scopeId(value: String)=java.security.MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}

@Composable internal fun SshPanel(status: JSONObject,model: CloudPcSshModel=viewModel()) {
    val state by model.state.collectAsState()
    val enabled=status.optJSONObject("features")?.optBoolean("ssh")==true
    val ssh=status.optJSONObject("ssh")
    var input by remember { mutableStateOf("") }
    var revoke by remember { mutableStateOf("") }
    com.jarves.mh.ui.WorkbenchHeading("Cloud PC", "SSH through your Cloud PC tunnel", "Key-only access through your machine’s authenticated tunnel.")
    Text("This machine has no direct dialable SSH address. The control plane carries encrypted SSH bytes over its authenticated WebSocket tunnel.")
    Text(ssh?.optString("note")?.takeIf { it.isNotBlank() } ?: "Server SSH support is not enabled yet.")
    if(!enabled) return
    Text(ssh?.optString("endpoint").orEmpty(),style=MaterialTheme.typography.bodySmall)
    Text("Key-only authentication. The private key stays encrypted in this phone's existing vault and is never displayed or uploaded.")
    LaunchedEffect(Unit) { model.listKeys() }
    Row { TextButton(onClick={model.authorize()}) { Text("Authorize this phone") }; TextButton(onClick={model.listKeys()}) { Text("Refresh keys") } }
    state.keys.forEach { key -> Row { Text(key.optString("name","Authorized key"),modifier=Modifier.weight(1f)); TextButton(onClick={revoke=key.optString("id")}) { Text("Revoke") } } }
    Text(state.connection)
    if(state.error.isNotBlank()) Text(state.error,color=MaterialTheme.colorScheme.error)
    com.jarves.mh.ui.WorkbenchActions { Button(onClick={model.connect(status.optString("machine_id"),ssh?.optString("user","cloudpc") ?: "cloudpc")}) { Text("Connect SSH") }; TextButton(onClick=model::detach) { Text("Disconnect SSH") } }
    Text("Disconnect closes this SSH shell. Use the persistent Terminal panel or tmux for commands that must survive a disconnect.",style=MaterialTheme.typography.bodySmall)
    SelectionContainer { Text(state.output,fontFamily=FontFamily.Monospace,modifier=Modifier.fillMaxWidth().heightIn(min=120.dp,max=360.dp).verticalScroll(rememberScrollState())) }
    OutlinedTextField(input,{input=it},label={Text("SSH shell input")},modifier=Modifier.fillMaxWidth())
    Row { TextButton(onClick={model.send(input+"\n");input=""}) { Text("Send") }; TextButton(onClick={model.send("\u0003")}) { Text("Ctrl-C") } }
    if(state.fingerprint.isNotBlank()) AlertDialog(onDismissRequest={model.approve(false)},title={Text("Verify SSH host key")},text={Text("Machine ${status.optString("machine_id")}\n${state.fingerprint}\nCompare this fingerprint with your trusted server before trusting it. Changed keys are rejected.")},confirmButton={TextButton(onClick={model.approve(true)}) { Text("Trust this fingerprint") }},dismissButton={TextButton(onClick={model.approve(false)}) { Text("Reject") }})
    if(revoke.isNotBlank()) AlertDialog(onDismissRequest={revoke=""},title={Text("Revoke this authorized key?")},confirmButton={TextButton(onClick={model.revoke(revoke);revoke=""}) { Text("Revoke") }},dismissButton={TextButton(onClick={revoke=""}) { Text("Cancel") }})
}
