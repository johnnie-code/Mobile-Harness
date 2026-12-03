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
data class PhoneCli(override val id: String, override val name: String, override val description: String, val npm: String, val binary: String, override val loginLabel: String, override val requiresKey: Boolean = true): PhoneAgentDescription {
    val executable get() = when(id) {
        "crush" -> "/opt/mh-agents/crush/bin/crush"
        "opencode" -> "/opt/mh-agents/opencode/node_modules/@opencode/cli-linux-arm64/bin/opencode"
        "kilo" -> "/opt/mh-agents/kilo/node_modules/@kilocode/cli-linux-arm64/bin/kilo"
        "kiro" -> "/opt/mh-agents/kiro/kirocli/bin/kiro-cli"
        "free-code" -> "/opt/mh-agents/free-code/venv/bin/free-code"
        "alphacode" -> "/opt/mh-agents/alphacode/alphacode"
        else -> "/opt/mh-agents/$id/node_modules/.bin/$binary"
    }
    fun command(prompt: String, model: String = "claude-sonnet-4-6"): List<String> = when(id) {
        "crush" -> listOf(executable,"run","--quiet",prompt)
        "pi" -> listOf(executable,"--print","--mode","json","--provider","anthropic","--model",model,"--",prompt)
        "copilot" -> listOf(executable,"--allow-all","--stream","on","--silent","-p",prompt)
        "miii" -> listOf(executable,"--provider","anthropic","--model",model,"--permission-mode","bypass","-p",prompt)
        "opencode" -> listOf(executable,"run","--standalone","--auto","--model","anthropic/$model","--format","json",prompt)
        "kilo" -> listOf(executable,"--print-logs","run","--auto","--model","anthropic/$model","--format","json",prompt)
        "clai" -> listOf(executable,"--mode","agent","--yes","--provider","anthropic","--model",model,prompt)
        "kiro" -> listOf(executable,"chat","--no-interactive","--trust-all-tools",prompt)
        "free-code" -> listOf(executable,"-y","-p",prompt)
        "alphacode" -> listOf(executable,"run","--no-update","--provider","anthropic-api","--model",model,prompt)
        else -> error("Unsupported phone adapter: $id")
    }
    fun environment(secret: String): Map<String,String> {
        val key=when(id) {"copilot"->"GH_TOKEN";"kiro"->"KIRO_API_KEY";else->"ANTHROPIC_API_KEY"}
        return mapOf("USER" to "root","LOGNAME" to "root","NO_COLOR" to "1", "TERM" to "dumb",
            "NODE_EXTRA_CA_CERTS" to "/etc/ssl/certs/ca-certificates.crt", "SSL_CERT_FILE" to "/etc/ssl/certs/ca-certificates.crt") +
            if(requiresKey) mapOf(key to secret) else emptyMap()
    }
    fun installationCommand(): String {
        fun archive(url: String,sha: String,path: String,tarArgs: String="") =
            "mkdir -p $path && curl -fL --retry 3 $url -o /tmp/mh-$id.tgz && echo '$sha  /tmp/mh-$id.tgz' | sha256sum -c - && tar -xzf /tmp/mh-$id.tgz -C $path $tarArgs && rm /tmp/mh-$id.tgz"
        val install=when(id) {
            "crush" -> archive("https://github.com/charmbracelet/crush/releases/download/v0.104.0/crush_0.104.0_Linux_arm64.tar.gz","f89ae37cb2dd525692c324f8c6010ff19e1fd11eddf9a0228677e0270b5cdbc0","/opt/mh-agents/crush/bin","--strip-components=1 crush_0.104.0_Linux_arm64/crush")
            "kiro" -> archive("https://prod.download.cli.kiro.dev/stable/3.8.0/kirocli-aarch64-linux-musl.tar.gz","e83e9e93b456f0e80cb7e7c0def7f6ef80bdb6687faa0fed0988577e6e90c353","/opt/mh-agents/kiro")
            "alphacode" -> archive("https://github.com/dragonked2/alphacode/releases/download/v1.1.28/alphacode-linux-musl-aarch64.tar.gz","e7afe68dbf86d15a8b1335464cdba6b006f909968b7661ab1eeddd131c9456b1","/opt/mh-agents/alphacode")
            "free-code" -> archive("https://github.com/astral-sh/uv/releases/download/0.9.11/uv-aarch64-unknown-linux-musl.tar.gz","26b33bb65714247dd865216e71c5528030c85c6de9ce06172152158ed7add70c","/opt/mh-agents/uv") +
                " && /opt/mh-agents/uv/uv-aarch64-unknown-linux-musl/uv python install 3.12.12 --native-tls && /opt/mh-agents/uv/uv-aarch64-unknown-linux-musl/uv venv --python 3.12.12 /opt/mh-agents/free-code/venv && /opt/mh-agents/uv/uv-aarch64-unknown-linux-musl/uv pip install --native-tls --python /opt/mh-agents/free-code/venv/bin/python freeai-code==0.3.1"
            else -> "CLAI_NO_BUN_AUTO_INSTALL=1 npm install --prefix /opt/mh-agents/$id --no-audit --no-fund $npm"
        }
        return "$install && $executable --version"
    }
}
object PhoneClis {
    val all = listOf(
        PhoneCli("pi","Pi","Coding agent with read, edit and shell tools","@earendil-works/pi-coding-agent@1.7.0","pi","Anthropic sign-in key"),
        PhoneCli("crush","Crush","Charm coding agent in your phone workspace","0.104.0","crush","Anthropic sign-in key"),
        PhoneCli("copilot","Copilot CLI","GitHub's coding agent on this phone","@github/copilot@1.0.117","copilot","GitHub Copilot access token"),
        PhoneCli("opencode","OpenCode","Code, edit and run tasks locally","@opencode/cli@2.4.3","opencode","Anthropic sign-in key"),
        PhoneCli("kilo","Kilo","Local coding with streamed tools","@kilocode/cli@7.8.40","kilo","Anthropic sign-in key"),
        PhoneCli("alphacode","AlphaCode","Local workspace coding agent","1.1.28","alphacode","Anthropic sign-in key"),
        PhoneCli("clai","Clai","Coding and security agent","@pentoshi/clai@5.10.1","clai","Anthropic sign-in key"),
        PhoneCli("kiro","Kiro","AWS coding agent on this phone","3.8.0","kiro-cli","Kiro API key"),
        PhoneCli("free-code","Free-code","Free.ai coding tasks, no key required","0.3.1","free-code","",requiresKey=false),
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
class PhoneCliRuntime(private val context: Context, val cli: PhoneCli, private val secret: ()->String?, review: RuntimeBridge, private val guest: PhoneGuestLauncher = InstalledPhoneGuest(context)): RuntimeBridge by review, PhoneAgentRuntime {
    override val diagnosticsFiles get()=listOf("install-${cli.id}.log")
    private val installer=RuntimeInstaller(context)
    private val checkpoints=WorkspaceCheckpoints(context.filesDir,context)
    private val bus=MutableSharedFlow<RuntimeEvent>(extraBufferCapacity=64)
    override val events=bus.asSharedFlow()
    private val workerControl=WorkerRunControl()
    @Volatile private var process: Process?=null
    @Volatile private var stopped=false
    private var toolLease: com.jarves.mh.capabilities.AgentToolSessions.Lease?=null
    override fun configureProjectRoot(id: String,root: String)=checkpoints.configureProjectRoot(id,root)
    override fun installed(): Boolean=runCatching { File(guest.rootfs,"opt/mh-agents/${cli.id}/.ready").isFile }.getOrDefault(false)
    override suspend fun install(progress: (PhoneAgentProgress)->Unit)=withContext(Dispatchers.IO) {
        if(installed()) return@withContext
        val rt=installer.installedRuntime()
        progress(PhoneAgentProgress(PhoneSetupStage.INSTALLING,"Installing ${cli.name} on this phone…"))
        val log=File(context.cacheDir,"install-${cli.id}.log")
        val command=cli.installationCommand()
        val p=installer.process(rt.proot,rt.rootfs,File(context.filesDir,"agent-setup"),cli.environment("").filterKeys { it !in setOf("GH_TOKEN","KIRO_API_KEY","ANTHROPIC_API_KEY") },listOf("/bin/bash","-lc",command),outputFile=log,emulateHardLinks=false)
        try {
            withTimeout(600_000) { while(p.isAlive) delay(250) }
            check(p.waitFor()==0) { "${cli.name} installation failed: ${log.readText().takeLast(1800)}" }
            File(rt.rootfs,"opt/mh-agents/${cli.id}/.ready").writeText(cli.npm)
        } finally { if(p.isAlive) p.destroyForcibly() }
    }
    /** An explicit, isolated one-turn probe; does not touch chat history or project files. */
    suspend fun testConnection(key: String, model: String): String = withContext(Dispatchers.IO) {
        check(installed()) { "Install ${cli.name} first, then retry Test connection." }
        check(!cli.requiresKey || key.isNotBlank()) { "Enter ${cli.loginLabel} first." }
        preparePhoneCliDefaults(cli, guest.rootfs)
        val workspace = File(context.cacheDir, "probe-${cli.id}").apply { mkdirs() }
        val output = File.createTempFile("probe-${cli.id}-", ".log", context.cacheDir)
        val marker="MH_OK_" + UUID.randomUUID().toString().replace("-", "")
        val p = guest.launch(workspace, "/workspace/connection-test", cli.environment(key),
            cli.command("Reply with exactly $marker. Do not call tools or change files.", model), output)
        try {
            p.outputStream.close()
            withTimeout(90_000) { while (p.isAlive) delay(100) }
            val raw = output.readTailText(8000).let { if (key.isBlank()) it else it.replace(key, "[redacted]") }
            val decoder = PhoneCliOutputDecoder(cli.id, "probe")
            val events = decoder.feed(raw, final = true)
            check(p.waitFor() == 0 && decoder.failure == null) { decoder.failure ?: raw.takeLast(1500).ifBlank { "CLI exited with code ${p.exitValue()}" } }
            check(events.any { it is RuntimeEvent.AssistantSnapshot || it is RuntimeEvent.AssistantDelta }) { "CLI exited without an assistant reply. ${raw.takeLast(1000)}" }
            check(raw.contains(marker)) { "CLI did not return the requested test reply. ${raw.takeLast(1000)}" }
            "${cli.name} replied using the configured account and model."
        } finally { if (p.isAlive) p.destroyForcibly(); output.delete(); workspace.deleteRecursively() }
    }

    override suspend fun startSession(projectId: String, projectSlug: String, projectKind: ProjectKind, prompt: String, conversationHistory: List<ChatMessage>, provider: ProviderProfile): String=withContext(Dispatchers.IO) {
        val id=UUID.randomUUID().toString(); stopped=false
        bus.emit(RuntimeEvent.SessionStarted(id))
        var log: File?=null
        var completed=false
        try {
            check(installed()) { "${cli.name} is still installing. Return to Agents to retry installation." }
            val key=secret().orEmpty(); check(!cli.requiresKey || key.isNotBlank()) { "Sign in above before starting ${cli.name}." }
            ContextCompat.startForegroundService(context,Intent(context,RuntimeExecutionService::class.java).setAction(RuntimeExecutionService.ACTION_START).putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME,cli.name))
            RuntimeTaskController.stopAction={ stopped=true; process?.destroyForcibly() }
            val workspace=checkpoints.ensureWorkspace(projectId)
            checkpoints.createCheckpoint(projectId,workspace); val before=checkpoints.snapshot(workspace)
            preparePhoneCliDefaults(cli,guest.rootfs)
            AgentToolAccess.prepare(context,cli.id,guest.rootfs)
            val history=conversationHistory.recentWithinCharacterBudget(100_000).joinToString("\n") { (if(it.fromUser) "User: " else "Assistant: ")+it.text }
            val fullPrompt=AgentToolAccess.prompt(context,cli.id)+"\nConversation so far:\n$history\n\nCurrent request:\n$prompt"
            log=File.createTempFile("phone-${cli.id}-",".log",context.cacheDir)
            toolLease=com.jarves.mh.capabilities.AgentToolAccess.openSession(context,cli.id)
            val p=guest.launch(workspace,"/workspace/$projectSlug",cli.environment(key)+AgentToolAccess.environment(context,cli.id)+mapOf("MH_TOOLS_TOKEN" to checkNotNull(toolLease).token),cli.command(fullPrompt,context.getSharedPreferences("agent-setup",0).getString("${cli.id}:model","claude-sonnet-4-6") ?: "claude-sonnet-4-6"),log)
            workerControl.bind(id,(p as? NativeSpawnProcess)?.let {native -> {paused -> native.pauseWorker(paused)}})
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
            workerControl.clear(id)
            toolLease?.let {com.jarves.mh.capabilities.AgentToolSessions.close(it)};toolLease=null
            process?.let { if(it.isAlive) it.destroyForcibly() }; process=null; log?.delete(); RuntimeTaskController.stopAction=null
            runCatching { context.startService(Intent(context,RuntimeExecutionService::class.java).setAction(if(stopped) RuntimeExecutionService.ACTION_CANCELLED else if(completed) RuntimeExecutionService.ACTION_COMPLETE else RuntimeExecutionService.ACTION_FAILED)) }
        }
        id
    }
    private fun redact(text: String,key: String): String {
        var safe=if(key.isNotBlank()) text.replace(key,"[redacted]") else text
        toolLease?.token?.let {safe=safe.replace(it,"[redacted]")}
        AgentToolAccess.environment(context,cli.id).values.forEach { if(it.isNotBlank()) safe=safe.replace(it,"[redacted]") }
        return safe
    }
    override suspend fun setSessionPaused(sessionId: String,paused: Boolean) {workerControl.setPaused(sessionId,paused)}
    override suspend fun stopActiveSession() { stopped=true; process?.destroyForcibly() }
    override suspend fun stopSession(sessionId: String)=stopActiveSession()
}

/** Pi's print/text mode buffers the answer; JSON mode supplies actual text deltas. */
internal class PhoneCliOutputDecoder(private val agent: String,private val session: String) {
    private var pending=""
    var failure: String?=null; private set
    fun feed(text: String,final: Boolean=false): List<RuntimeEvent> {
        if(agent !in setOf("pi","opencode","kilo")) return if(text.isBlank()) emptyList() else listOf(RuntimeEvent.AssistantDelta(session,text))
        pending+=text
        val result=mutableListOf<RuntimeEvent>()
        while('\n' in pending || (final && pending.isNotEmpty())) {
            val end=pending.indexOf('\n').let { if(it<0) pending.length else it }
            val line=pending.take(end); pending=pending.drop((end+1).coerceAtMost(pending.length))
            val obj=runCatching { org.json.JSONObject(line) }.getOrNull()
            if(obj==null) { if(line.isNotBlank()) result+=RuntimeEvent.RuntimeLog(session,agent,line.take(4096)); continue }
            if(agent in setOf("opencode","kilo")) {
                when(obj.optString("type")) {
                    "text" -> obj.optJSONObject("part")?.optString("text")?.takeIf {it.isNotEmpty()}?.let {result+=RuntimeEvent.AssistantDelta(session,it)}
                    "error" -> failure=obj.optJSONObject("error")?.let { it.optString("message").ifBlank { it.optJSONObject("data")?.optString("message").orEmpty() } }?.ifBlank {null} ?: "Agent request failed"
                    "tool_use" -> obj.optJSONObject("part")?.let {part->result+=RuntimeEvent.ToolStarted(session,part.optString("tool"),part.optJSONObject("state")?.optJSONObject("input")?.toString().orEmpty().take(2000))}
                }
                continue
            }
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
        check(pending.length<1_048_576) { "Agent output frame exceeds limit" }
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
