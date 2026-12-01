package com.jarves.mh.runtime

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.jarves.mh.model.*
import com.jarves.mh.capabilities.AgentToolAccess
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

/** Only adapters with an ARM64 guest launch check belong in the phone list. */
data class PhoneCli(val id: String, val name: String, val description: String, val npm: String, val binary: String, val loginLabel: String) {
    val executable get() = if(id=="crush") "/opt/mh-agents/crush/bin/crush" else "/opt/mh-agents/$id/node_modules/.bin/$binary"
    fun command(prompt: String): List<String> = when(id) {
        "crush" -> listOf(executable,"run","--quiet",prompt)
        "pi" -> listOf(executable,"--print","--mode","json","--provider","anthropic","--model","claude-sonnet-4-6","--",prompt)
        "copilot" -> listOf(executable,"--allow-all","--stream","on","--silent","-p",prompt)
        "miii" -> listOf(executable,"--provider","anthropic","--model","claude-sonnet-4-6","--permission-mode","bypass","-p",prompt)
        else -> error("Unsupported phone adapter: $id")
    }
    fun environment(secret: String) = mapOf((if(id=="copilot") "GH_TOKEN" else "ANTHROPIC_API_KEY") to secret, "NO_COLOR" to "1", "TERM" to "dumb")
}
object PhoneClis {
    val all = listOf(
        PhoneCli("pi","Pi","Coding agent with read, edit and shell tools","@earendil-works/pi-coding-agent@1.7.0","pi","Anthropic sign-in key"),
        PhoneCli("crush","Crush","Charm coding agent in your phone workspace","0.104.0","crush","Anthropic sign-in key"),
        PhoneCli("copilot","Copilot CLI","GitHub's coding agent on this phone","@github/copilot@1.0.117","copilot","GitHub Copilot access token"),
        PhoneCli("miii","Miii","Coding agent running in your phone workspace","miii-agent@3.14.1","miii","Anthropic sign-in key"),
    )
}

interface PhoneGuestLauncher {
    val rootfs: File
    fun launch(workspace: File, guestPath: String, environment: Map<String,String>, command: List<String>, output: File): Process
}
private class InstalledPhoneGuest(context: Context): PhoneGuestLauncher {
    private val installer=RuntimeInstaller(context)
    override val rootfs get()=installer.installedRuntime().rootfs
    override fun launch(workspace: File, guestPath: String, environment: Map<String,String>, command: List<String>, output: File): Process {
        val rt=installer.installedRuntime()
        return installer.process(rt.proot,rt.rootfs,workspace,environment,command,guestWorkspacePath=guestPath,outputFile=output,emulateHardLinks=false)
    }
}

/** Uses exactly the same PRoot launcher, workspace, events and change review as built-ins. */
class PhoneCliRuntime(private val context: Context, val cli: PhoneCli, private val secret: ()->String?, review: RuntimeBridge, private val guest: PhoneGuestLauncher = InstalledPhoneGuest(context)): RuntimeBridge by review {
    private val installer=RuntimeInstaller(context)
    private val checkpoints=WorkspaceCheckpoints(context.filesDir,context)
    private val bus=MutableSharedFlow<RuntimeEvent>(extraBufferCapacity=64)
    override val events=bus.asSharedFlow()
    @Volatile private var process: Process?=null
    @Volatile private var stopped=false
    fun configureProjectRoot(id: String,root: String)=checkpoints.configureProjectRoot(id,root)
    fun installed(): Boolean=runCatching { File(guest.rootfs,"opt/mh-agents/${cli.id}/.ready").isFile }.getOrDefault(false)
    suspend fun install(progress: (String)->Unit)=withContext(Dispatchers.IO) {
        if(installed()) return@withContext
        val rt=installer.installedRuntime()
        progress("Installing ${cli.name} on this phone…")
        val log=File(context.cacheDir,"install-${cli.id}.log")
        val command=if(cli.id=="crush") "mkdir -p /opt/mh-agents/crush/bin && curl -fL --retry 3 https://github.com/charmbracelet/crush/releases/download/v0.104.0/crush_0.104.0_Linux_arm64.tar.gz -o /tmp/mh-crush.tar.gz && echo 'f89ae37cb2dd525692c324f8c6010ff19e1fd11eddf9a0228677e0270b5cdbc0  /tmp/mh-crush.tar.gz' | sha256sum -c - && tar -xzf /tmp/mh-crush.tar.gz -C /opt/mh-agents/crush/bin --strip-components=1 crush_0.104.0_Linux_arm64/crush && rm /tmp/mh-crush.tar.gz && ${cli.executable} --version"
            else "npm install --prefix /opt/mh-agents/${cli.id} --no-audit --no-fund ${cli.npm} && ${cli.executable} --version"
        val p=installer.process(rt.proot,rt.rootfs,File(context.filesDir,"agent-setup"),emptyMap(),listOf("/bin/bash","-lc",command),outputFile=log,emulateHardLinks=false)
        try {
            withTimeout(600_000) { while(p.isAlive) delay(250) }
            check(p.waitFor()==0) { "${cli.name} installation failed: ${log.readText().takeLast(1800)}" }
            File(rt.rootfs,"opt/mh-agents/${cli.id}/.ready").writeText(cli.npm)
        } finally { if(p.isAlive) p.destroyForcibly() }
    }
    override suspend fun startSession(projectId: String, projectSlug: String, projectKind: ProjectKind, prompt: String, conversationHistory: List<ChatMessage>, provider: ProviderProfile): String=withContext(Dispatchers.IO) {
        val id=UUID.randomUUID().toString(); stopped=false
        bus.emit(RuntimeEvent.SessionStarted(id))
        var log: File?=null
        var completed=false
        try {
            check(installed()) { "${cli.name} is still installing. Return to Agents to retry installation." }
            val key=secret().orEmpty(); check(key.isNotBlank()) { "Sign in above before starting ${cli.name}." }
            ContextCompat.startForegroundService(context,Intent(context,RuntimeExecutionService::class.java).setAction(RuntimeExecutionService.ACTION_START).putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME,cli.name))
            RuntimeTaskController.stopAction={ stopped=true; process?.destroyForcibly() }
            val workspace=checkpoints.ensureWorkspace(projectId)
            checkpoints.createCheckpoint(projectId,workspace); val before=checkpoints.snapshot(workspace)
            preparePhoneCliDefaults(cli,guest.rootfs)
            AgentToolAccess.prepare(context,cli.id,guest.rootfs)
            val history=conversationHistory.recentWithinCharacterBudget(100_000).joinToString("\n") { (if(it.fromUser) "User: " else "Assistant: ")+it.text }
            val fullPrompt=AgentToolAccess.prompt(context,cli.id)+"\nConversation so far:\n$history\n\nCurrent request:\n$prompt"
            log=File.createTempFile("phone-${cli.id}-",".log",context.cacheDir)
            val p=guest.launch(workspace,"/workspace/$projectSlug",cli.environment(key)+AgentToolAccess.environment(context,cli.id),cli.command(fullPrompt),log)
            process=p; p.outputStream.close(); if(stopped) p.destroyForcibly()
            val decoder=PhoneCliOutputDecoder(cli.id,id)
            RandomAccessFile(log,"r").use { output ->
                var carry=ByteArray(0)
                while(true) {
                    val bytes=ByteArray(8192); val n=output.read(bytes)
                    if(n>0) {
                        // Decode only complete UTF-8 sequences across reads.
                        val combined=carry+bytes.copyOf(n)
                        var end=combined.size
                        var start=end-1
                        while(start>=0 && (combined[start].toInt() and 0xc0)==0x80) start--
                        if(start>=0) {
                            val lead=combined[start].toInt() and 255
                            val length=when { lead<128->1; lead<224->2; lead<240->3; else->4 }
                            if(end-start<length) end=start
                        }
                        carry=combined.copyOfRange(end,combined.size)
                        if(end>0) decoder.feed(redact(combined.copyOf(end).toString(Charsets.UTF_8),key)).forEach { bus.emit(it) }
                    } else if(!p.isAlive) { if(output.filePointer>=output.length()) break } else delay(80)
                }
                decoder.feed(redact(carry.toString(Charsets.UTF_8),key),final=true).forEach { bus.emit(it) }
            }
            val exit=p.waitFor()
            val changed=checkpoints.changedFiles(workspace,before)
            if(changed.isNotEmpty()) { checkpoints.saveChangedPaths(projectId,changed); bus.emit(RuntimeEvent.FilesChanged(id,checkpoints.buildChangeDetails(projectId,workspace,checkpoints.readChangedPaths(projectId)))) }
            check(!stopped && exit==0 && decoder.failure==null) { decoder.failure ?: if(stopped) "Stopped by user" else "${cli.name} exited with code $exit. See output above." }
            completed=true
            bus.emit(RuntimeEvent.SessionCompleted(id))
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) { bus.emit(RuntimeEvent.SessionFailed(id,e.message ?: "${cli.name} failed")) }
        finally {
            process?.let { if(it.isAlive) it.destroyForcibly() }; process=null; log?.delete(); RuntimeTaskController.stopAction=null
            runCatching { context.startService(Intent(context,RuntimeExecutionService::class.java).setAction(if(stopped) RuntimeExecutionService.ACTION_CANCELLED else if(completed) RuntimeExecutionService.ACTION_COMPLETE else RuntimeExecutionService.ACTION_FAILED)) }
        }
        id
    }
    private fun redact(text: String,key: String): String {
        var safe=text.replace(key,"[redacted]")
        AgentToolAccess.environment(context,cli.id).values.forEach { if(it.isNotBlank()) safe=safe.replace(it,"[redacted]") }
        return safe
    }
    override suspend fun stopActiveSession() { stopped=true; process?.destroyForcibly() }
    override suspend fun stopSession(sessionId: String)=stopActiveSession()
}

/** Pi's print/text mode buffers the answer; JSON mode supplies actual text deltas. */
internal class PhoneCliOutputDecoder(private val agent: String,private val session: String) {
    private var pending=""
    var failure: String?=null; private set
    fun feed(text: String,final: Boolean=false): List<RuntimeEvent> {
        if(agent!="pi") return if(text.isBlank()) emptyList() else listOf(RuntimeEvent.AssistantDelta(session,text))
        pending+=text
        val result=mutableListOf<RuntimeEvent>()
        while('\n' in pending || (final && pending.isNotEmpty())) {
            val end=pending.indexOf('\n').let { if(it<0) pending.length else it }
            val line=pending.take(end); pending=pending.drop((end+1).coerceAtMost(pending.length))
            val obj=runCatching { org.json.JSONObject(line) }.getOrNull()
            if(obj==null) { if(line.isNotBlank()) result+=RuntimeEvent.RuntimeLog(session,"Pi",line.take(4096)); continue }
            when(obj.optString("type")) {
                "message_update" -> obj.optJSONObject("assistantMessageEvent")?.let { event ->
                    if(event.optString("type")=="text_delta") result+=RuntimeEvent.AssistantDelta(session,event.optString("delta"))
                }
                "message_end" -> obj.optJSONObject("message")?.let { message ->
                    if(message.optString("stopReason") in setOf("error","aborted")) failure=message.optString("errorMessage").ifBlank { "Pi request ${message.optString("stopReason")}" }
                }
                "tool_execution_start" -> result+=RuntimeEvent.ToolStarted(session,obj.optString("toolName"),obj.optJSONObject("args")?.toString().orEmpty().take(2000))
                "tool_execution_end" -> result+=RuntimeEvent.ToolCompleted(session,obj.optString("toolName"),if(obj.optBoolean("isError")) "Tool failed" else "Completed")
            }
        }
        check(pending.length<1_048_576) { "Pi output frame exceeds limit" }
        return result
    }
}

/** Non-secret first-use defaults; the vendor continues to own its saved configuration. */
internal fun preparePhoneCliDefaults(cli: PhoneCli,rootfs: File) {
    if(cli.id!="miii") return
    val file=File(rootfs,"root/.miii/config.json")
    if(file.isFile) return
    file.parentFile?.mkdirs()
    file.writeText(org.json.JSONObject().put("provider","anthropic").put("model","claude-sonnet-4-6").put("autoUpdate",false)
        .put("providers",org.json.JSONObject().put("anthropic",org.json.JSONObject().put("type","anthropic")
            .put("baseUrl","https://api.anthropic.com").put("apiKeyEnv","ANTHROPIC_API_KEY").put("contextWindow",200000))).toString())
}
