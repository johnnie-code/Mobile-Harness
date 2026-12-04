package com.jarves.mh.runtime

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.jarves.mh.model.*
import com.jarves.mh.capabilities.AgentToolAccess
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID

/** Local MiMo server uses the same guest, checkpoints, events and approval UI as other agents. */
class MimoRuntimeBridge(
    private val context: Context,
    private val secret: () -> String?,
    review: RuntimeBridge,
    private val conversation: (String) -> String?,
    private val saveConversation: (String, String) -> Unit,
    private val execution: GuestExecutionOptions = GuestExecutionOptions(),
) : RuntimeBridge by review, PhoneAgentRuntime {
    override val capabilities = setOf(AgentCapability.API_KEY, AgentCapability.MODEL_PICKER, AgentCapability.RESUME, AgentCapability.INTERACTIVE_APPROVALS)
    override val supportsSetupCancellation = true
    override val diagnosticsFiles = listOf("install-mimo.log", "mimo-version.log", execution.logName("mimo-server.log"))
    private val installer = RuntimeInstaller(context)
    private val checkpoints = WorkspaceCheckpoints(context.filesDir, context)
    private val bus = MutableSharedFlow<RuntimeEvent>(extraBufferCapacity = 64)
    override val events = bus.asSharedFlow()
    @Volatile private var server: Process? = null
    @Volatile private var api: MimoApi? = null
    @Volatile private var remoteSession: String? = null
    @Volatile private var localSession: String? = null
    @Volatile private var stopped = false
    @Volatile private var permissionFailure: String? = null
    private val approvals = RuntimeApprovalQueue()
    private val sessionGrants = SessionToolGrants()
    private val preferences = context.getSharedPreferences("mimo-agent", Context.MODE_PRIVATE)

    private fun runtime(): InstalledRuntime = try { installer.installedRuntime() } catch (e: Exception) {
        throw PhoneAgentSetupException("Set up the phone runtime in Settings → All settings, then retry MiMo Code.",e)
    }

    override fun configureProjectRoot(id: String, root: String) = checkpoints.configureProjectRoot(id, root)
    override fun installed(): Boolean = runCatching {
        File(installer.installedRuntime().rootfs, "root/.mimocode/bin/mimo").canExecute()
    }.getOrDefault(false)

    override suspend fun install(progress: (PhoneAgentProgress) -> Unit) = withContext(Dispatchers.IO) {
        progress(PhoneAgentProgress(PhoneSetupStage.CHECKING,"Checking MiMo Code on this phone…"))
        if (installed() && verifyExecutable()) return@withContext
        progress(PhoneAgentProgress(PhoneSetupStage.INSTALLING,"Installing MiMo Code…"))
        val runtime = runtime()
        val log = File(context.cacheDir, "install-mimo.log")
        val process = installer.process(runtime.proot, runtime.rootfs, File(context.filesDir, "agent-setup"),
            emptyMap(), listOf("/bin/bash", "-lc", INSTALL), outputFile = log, emulateHardLinks = false)
        try {
            withTimeout(600_000) { while (process.isAlive) delay(250) }
            if (process.waitFor() != 0 || !verifyExecutable()) throw PhoneAgentSetupException("Couldn’t install MiMo Code. Check your connection and try again.")
        } catch (e: TimeoutCancellationException) { throw PhoneAgentSetupException("MiMo Code installation timed out. Check your connection and try again.",e) }
        finally { if (process.isAlive) process.destroyForcibly() }
    }

    private suspend fun verifyExecutable(): Boolean {
        val runtime = runtime()
        val process = installer.process(runtime.proot, runtime.rootfs, File(context.filesDir, "agent-setup"),
            emptyMap(), listOf(EXECUTABLE, "--version"), outputFile = File(context.cacheDir, "mimo-version.log"), emulateHardLinks = false)
        return try {
            withTimeout(30_000) { while (process.isAlive) delay(100) }
            process.waitFor() == 0 && File(context.cacheDir,"mimo-version.log").readTailText(1024).trim() == "0.1.18"
        } catch (e: TimeoutCancellationException) { false }
        finally { if (process.isAlive) process.destroyForcibly() }
    }

    /** Real provider discovery, without starting a model turn. No guessed model catalog. */
    override suspend fun discoverModels(): List<Pair<String, String>> = discoverSetupModels(null)
    suspend fun discoverSetupModels(key: String?): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        check(localSession == null) { "Stop the current run before checking models." }
        try {
            startServer(File(context.filesDir, "agent-setup"), "/workspace/agent-setup", keyOverride = key)
            MimoModel.connected(checkNotNull(api).providers()).map { it.key to it.name }.also {
                if (it.isEmpty()) throw PhoneAgentSetupException("No connected models. Check your Anthropic API key, then try again.")
            }
        } catch (e: TimeoutCancellationException) { throw PhoneAgentSetupException("MiMo Code couldn’t start on this phone. Try again and inspect the install log.",e) }
        finally { closeServer() }
    }

    suspend fun testConnection(key: String, modelKey: String): String = withContext(Dispatchers.IO) {
        check(localSession == null) { "Stop the current run before testing." }
        try {
            startServer(File(context.cacheDir, "mimo-probe").apply { mkdirs() }, "/workspace/mimo-probe", keyOverride = key)
            val client = checkNotNull(api)
            val models = MimoModel.connected(client.providers())
            val selected = if(modelKey.isBlank()) models.firstOrNull() ?: error("No connected MiMo models.") else models.firstOrNull { it.key == modelKey } ?: error("Choose an available MiMo model first.")
            val session = client.createSession()
            var answered = false
            withTimeout(90_000) {
                MimoTurn(client).run(session, "probe", "Reply exactly OK. Do not use tools.", selected, { false }) { event ->
                    if (event is RuntimeEvent.ToolRequested) client.permission(event.request.approvalId, false)
                    if (event is RuntimeEvent.AssistantSnapshot) answered = true
                }
            }
            check(answered) { "MiMo completed without an assistant reply." }
            "MiMo replied using the selected model."
        } finally { closeServer() }
    }

    override fun selectModel(key: String) { preferences.edit().apply { if(key.isBlank()) remove("model") else putString("model", key) }.apply() }
    override fun selectedModel(): String? = preferences.getString("model", null)?.takeIf {it.isNotBlank()}

    private var toolLease: com.jarves.mh.capabilities.AgentToolSessions.Lease?=null
    private suspend fun startServer(workspace: File, guestPath: String, cancelable: Boolean=false, keyOverride: String? = null) {
        check(!cancelable || !stopped) {"Stopped by user"}
        check(installed()) { "Install MiMo Code from Agents before starting." }
        val key = keyOverride ?: secret().orEmpty()
        check(key.isNotBlank()) { "Sign in to MiMo Code with an Anthropic API key first." }
        val runtime = runtime()
        AgentToolAccess.prepare(context,"mimo",runtime.rootfs)
        val port = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val password = UUID.randomUUID().toString() + UUID.randomUUID().toString()
        val config = JSONObject().put("permission", "ask").put("autoupdate", false)
            .put("provider", JSONObject().put("anthropic", JSONObject().put("options", JSONObject().put("apiKey", "{env:ANTHROPIC_API_KEY}"))))
        check(!cancelable || !stopped) {"Stopped by user"}
        toolLease=com.jarves.mh.capabilities.AgentToolAccess.openSession(context,"mimo")
        server = installer.process(runtime.proot, runtime.rootfs, workspace,
            mapOf("ANTHROPIC_API_KEY" to key, "MIMOCODE_SERVER_PASSWORD" to password,
                "MIMOCODE_SERVER_USERNAME" to "mimocode", "MIMOCODE_CONFIG_CONTENT" to config.toString()) + AgentToolAccess.environment(context,"mimo") + mapOf("MH_TOOLS_TOKEN" to checkNotNull(toolLease).token),
            listOf(EXECUTABLE, "serve", "--hostname", "127.0.0.1", "--port", port.toString()),
            guestWorkspacePath = guestPath, outputFile = File(context.cacheDir, execution.logName("mimo-server.log")), emulateHardLinks = false, pseudoTerminal = true, detachedSession = true, additionalBindings = execution.additionalBindings)
        val client = MimoApi("http://127.0.0.1:$port/", password)
        api = client
        withTimeout(90_000) {
            while (true) {
                check(!cancelable || !stopped) {"Stopped by user"}
                check(server?.isAlive == true) { "MiMo Code could not start on this phone. Retry from Agents." }
                if (runCatching { client.health().optBoolean("healthy") }.getOrDefault(false)) break
                delay(250)
            }
        }
    }

    override suspend fun startSession(projectId: String, projectSlug: String, projectKind: ProjectKind,
        prompt: String, conversationHistory: List<ChatMessage>, provider: ProviderProfile): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        localSession = id; stopped = false; permissionFailure = null
        var completed = false
        var failure: String? = null
        var workspace: File? = null
        var before: Map<String,String>? = null
        bus.emit(RuntimeEvent.SessionStarted(id))
        try {
            check(!stopped) {"Stopped by user"}
            if(execution.ownsForeground) ContextCompat.startForegroundService(context, Intent(context, RuntimeExecutionService::class.java)
                .setAction(RuntimeExecutionService.ACTION_START).putExtra(RuntimeExecutionService.EXTRA_PROJECT_NAME, projectSlug))
            if(execution.ownsForeground) RuntimeTaskController.stopAction = { stopped = true; api?.cancel(); server?.destroy() }
            val activeWorkspace = checkpoints.ensureWorkspace(projectId)
            workspace = activeWorkspace
            checkpoints.createCheckpoint(projectId, activeWorkspace)
            before = checkpoints.snapshot(activeWorkspace)
            startServer(activeWorkspace, "/workspace/$projectSlug", cancelable=true)
            check(!stopped) {"Stopped by user"}
            val client = checkNotNull(api)
            val models = MimoModel.connected(client.providers())
            val selected = selectedModel()
            val model = if (selected == null) models.firstOrNull() ?: error("No connected MiMo models. Check your account in Agents and retry.")
                else models.firstOrNull { it.key == selected } ?: error("The selected MiMo model is unavailable. Choose a model in Agents and retry.")
            val previous = conversation(projectId)
            val remote = if (previous != null) { client.session(previous); previous } else client.createSession().also { saveConversation(projectId, it) }
            remoteSession = remote
            val history = if (previous == null) conversationHistory.recentWithinCharacterBudget(100_000)
                .joinToString("\n") { (if (it.fromUser) "User: " else "Assistant: ") + it.text } else ""
            val instructions = com.jarves.mh.instructions.AgentContextStore(context).prompt("mimo", execution.instructionProjectId ?: projectId) + AgentToolAccess.prompt(context,"mimo")
            MimoTurn(client).run(remote, id,
                instructions + if (history.isBlank()) prompt else "Conversation so far:\n$history\n\nCurrent request:\n$prompt",
                model, { stopped }) { mapped ->
                if (mapped is RuntimeEvent.ToolRequested) {
                    if(sessionGrants.contains(mapped.request)) client.permission(mapped.request.approvalId,true)
                    else approvals.offer(mapped.request)?.let { bus.emit(RuntimeEvent.ToolRequested(id,it)) }
                } else bus.emit(mapped)
            }
            completed = true
        } catch (e: TimeoutCancellationException) { failure = "MiMo Code timed out while starting. Retry from Agents." }
        catch (e: CancellationException) { stopped = true; throw e }
        catch (e: Exception) {
            failure = permissionFailure ?: if (stopped) "Stopped by user" else (e.message ?: "MiMo Code could not finish. Retry from Chat.").let { message -> secret()?.takeIf(String::isNotBlank)?.let { message.replace(it,"[redacted]") } ?: message }
        } finally {
            // Preserve file review after errors and cancellation as well as successful turns.
            withContext(NonCancellable + Dispatchers.IO) {
                if (!completed) runCatching { remoteSession?.let { api?.abort(it) } }
                closeServer()
                val root = workspace
                val snapshot = before
                if (root != null && snapshot != null) {
                    runCatching {
                        val changed = checkpoints.changedFiles(root, snapshot)
                        if (changed.isNotEmpty()) {
                            checkpoints.saveChangedPaths(projectId, changed)
                            bus.emit(RuntimeEvent.FilesChanged(id, checkpoints.buildChangeDetails(projectId, root, checkpoints.readChangedPaths(projectId))))
                        }
                    }.onFailure { completed = false; failure = "MiMo file review could not be prepared. Your files remain in the workspace." }
                }
                bus.emit(if (completed) RuntimeEvent.SessionCompleted(id) else RuntimeEvent.SessionFailed(id, failure ?: "Stopped by user"))
            }
            localSession = null; approvals.clear(); sessionGrants.clear(); if(execution.ownsForeground) RuntimeTaskController.stopAction = null
            if(execution.ownsForeground) runCatching { context.startService(Intent(context, RuntimeExecutionService::class.java).setAction(
                if (stopped) RuntimeExecutionService.ACTION_CANCELLED else if (completed) RuntimeExecutionService.ACTION_COMPLETE else RuntimeExecutionService.ACTION_FAILED)) }
        }
        id
    }

    override suspend fun respondToApproval(request: ToolRequest, approved: Boolean) = replyToApproval(request,approved,false)
    override suspend fun respondToApprovalForSession(request: ToolRequest) = replyToApproval(request,true,true)
    private suspend fun replyToApproval(request: ToolRequest, approved: Boolean, remember: Boolean): Unit = withContext(Dispatchers.IO) {
        check(request.sessionId == localSession) { "This permission request has expired. Retry the turn." }
        if (!approvals.claim(request)) return@withContext
        try {
            checkNotNull(api).permission(request.approvalId, approved)
            if(remember)sessionGrants.allow(request)
            bus.emit(if (approved) RuntimeEvent.ToolApproved(request.sessionId, request.approvalId)
                else RuntimeEvent.ToolRejected(request.sessionId, request.approvalId))
            approvals.complete()?.let {bus.emit(RuntimeEvent.ToolRequested(request.sessionId,it))}
        } catch (e: Exception) {
            permissionFailure = "MiMo permission could not be sent. Retry the turn."
            api?.cancel(); server?.destroy()
            throw IllegalStateException(checkNotNull(permissionFailure),e)
        }
    }
    override suspend fun setSessionPaused(sessionId: String, paused: Boolean) {
        error("MiMo Code does not expose a safe pause protocol. Use Stop, then send a correction; its server and permission replies must stay responsive.")
    }
    override suspend fun stopSession(sessionId: String) { if (sessionId == localSession) stopActiveSession() }
    override suspend fun stopActiveSession(): Unit = withContext(Dispatchers.IO) {
        stopped = true
        runCatching { remoteSession?.let { api?.abort(it) } }
        api?.cancel(); server?.destroy()
        Unit
    }
    private fun closeServer() {
        toolLease?.let {com.jarves.mh.capabilities.AgentToolSessions.close(it)};toolLease=null
        api?.cancel(); api = null; remoteSession = null
        server?.let { it.destroy(); if (it.isAlive) it.destroyForcibly() }; server = null
    }
    companion object {
        const val EXECUTABLE = "/root/.mimocode/bin/mimo"
        const val INSTALL = "set -o pipefail; curl -fsSL https://mimo.xiaomi.com/install | bash -s -- --version 0.1.18 --no-modify-path"
    }
}
