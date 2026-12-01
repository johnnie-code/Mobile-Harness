package com.jarves.mh.pocketforge

import android.content.Context
import com.jarves.mh.model.*
import com.jarves.mh.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.UUID

/** Reuses native chat events and change review; inference and orchestration live on PocketForge. */
class PocketforgeRuntimeBridge(
    private val context: Context,
    private val changeReview: RuntimeBridge,
    private val conversation: (String) -> String?,
    private val saveConversation: (String, String) -> Unit,
) : RuntimeBridge by changeReview {
    private val bus = MutableSharedFlow<RuntimeEvent>(extraBufferCapacity = 64)
    override val events = bus.asSharedFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checkpoints = WorkspaceCheckpoints(context.filesDir, context)
    @Volatile private var activeId: String? = null
    @Volatile private var activeClient: PocketforgeSessionClient? = null
    private var polling: Job? = null
    @Volatile private var cancelRequested = false
    fun configureProjectRoot(id: String, root: String) = checkpoints.configureProjectRoot(id, root)
    fun ownsProject(id: String): Boolean = activeProject == id && activeId != null
    @Volatile private var activeProject: String? = null

    override suspend fun startSession(projectId: String, projectSlug: String, projectKind: ProjectKind, prompt: String,
        conversationHistory: List<ChatMessage>, provider: ProviderProfile): String {
        cancelRequested = false
        val localId = UUID.randomUUID().toString()
        bus.emit(RuntimeEvent.SessionStarted(localId))
        activeId = localId
        activeProject = projectId
        // One request ID for this send, reused by any caller-level retry of this turn.
        val requestId = UUID.randomUUID().toString()
        polling = scope.launch {
            var nativeId: String? = null
            var baseline: Map<String, String>? = null
            try {
                if (!PocketforgeWorkerService.isRunning.value) throw WorkerFailure("RUNTIME_UNAVAILABLE", "Start the PocketForge phone worker before sending a chat prompt")
                val settings = PocketforgeSettings(context)
                val client = PocketforgeSessionClient(settings.endpoint, settings.token())
                activeClient = client
                val workerId = context.getSharedPreferences("pocketforge_worker", Context.MODE_PRIVATE).getString("installation_id", null)
                    ?: throw WorkerFailure("RUNTIME_UNAVAILABLE", "Phone worker has no installation identity")
                nativeId = conversation(projectId) ?: client.create(workerId, projectId).let { created ->
                    if (created.getString("workerId") != workerId || created.getString("projectId") != projectId)
                        throw WorkerFailure("INVALID_INPUT", "Server returned a native session bound to another phone or project")
                    created.getString("sessionId").also { saveConversation(projectId, it) }
                }
                remoteId = nativeId
                var beforePage = client.poll(nativeId, 0)
                validateBinding(beforePage, workerId, projectId)
                if (beforePage.optString("status") in setOf("running", "cancelling"))
                    throw WorkerFailure("BUSY", "This native session already has a running turn; cancel it before sending again")
                var cursor = beforePage.optInt("nextCursor", 0)
                while (beforePage.optBoolean("hasMore")) {
                    beforePage = client.poll(nativeId, cursor)
                    validateBinding(beforePage, workerId, projectId)
                    cursor = beforePage.getInt("nextCursor")
                }
                if (cancelRequested) { bus.emit(RuntimeEvent.SessionCompleted(localId)); return@launch }
                val workspace = checkpoints.ensureWorkspace(projectId)
                checkpoints.createCheckpoint(projectId, workspace)
                baseline = checkpoints.snapshot(workspace)
                val turnId = client.turn(nativeId, prompt, requestId).getString("turnId")
                if (cancelRequested) client.cancel(nativeId)
                var terminal = false
                while (isActive && !terminal) {
                    val page = client.poll(nativeId, cursor)
                    validateBinding(page, workerId, projectId)
                    val messages = page.optJSONArray("messages")
                    if (messages != null) for (index in 0 until messages.length()) {
                        val message = messages.getJSONObject(index)
                        if (message.optString("role") == "assistant" && message.optString("turnId") == turnId) bus.emit(RuntimeEvent.AssistantSnapshot(localId,
                            "pocketforge-$nativeId-${message.getString("id")}", message.optString("text").takeLast(200000)))
                    }
                    val events = page.optJSONArray("events")
                    if (events != null) for (index in 0 until events.length()) {
                        val event = events.getJSONObject(index)
                        if (event.optInt("id") <= cursor || event.optString("turnId") != turnId) continue
                        val detail = event.optJSONObject("detail") ?: org.json.JSONObject()
                        when (event.optString("kind")) {
                            "tool.started" -> bus.emit(RuntimeEvent.ToolStarted(localId, detail.optString("operation"), detail.optString("summary")))
                            "tool.completed" -> bus.emit(RuntimeEvent.ToolCompleted(localId, detail.optString("operation"),
                                detail.optString("outputTail").ifBlank { if (detail.optBoolean("ok")) "Completed" else detail.optString("code") }))
                            "turn.failed" -> throw WorkerFailure(detail.optString("code", "EXECUTION_FAILED"), detail.optString("message", "PocketForge turn failed"))
                            "turn.completed", "turn.cancelled" -> terminal = true
                        }
                    }
                    cursor = page.optInt("nextCursor", cursor)
                    if (page.optString("status") in setOf("failed", "closed")) throw WorkerFailure("EXECUTION_FAILED", "PocketForge native session ${page.optString("status")}")
                    if (!terminal && !page.optBoolean("hasMore")) delay(1000)
                }
                publishChanges(localId, projectId, baseline)
                baseline = null
                bus.emit(RuntimeEvent.SessionCompleted(localId))
            } catch (cancelled: CancellationException) {
                bus.emit(RuntimeEvent.SessionFailed(localId, "PocketForge polling interrupted; remote cancellation must be confirmed"))
                throw cancelled
            } catch (error: Exception) {
                runCatching { publishChanges(localId, projectId, baseline) }
                val uncertain = error is java.io.IOException ||
                    ((error as? PocketforgeClient.PocketforgeException)?.httpStatus ?: 0) >= 500
                if (uncertain) {
                    runCatching { nativeId?.let { activeClient?.cancel(it) } }
                    withContext(Dispatchers.Main) {
                        context.startService(android.content.Intent(context, PocketforgeWorkerService::class.java).setAction(PocketforgeWorkerService.STOP))
                    }
                }
                bus.emit(RuntimeEvent.SessionFailed(localId, (error.message ?: "PocketForge native session failed") +
                    if (uncertain) ". Phone worker stopped because remote state is unconfirmed; check the server before restarting it." else ""))
            } finally {
                activeId = null; activeProject = null; remoteId = null; activeClient = null
            }
        }
        return localId
    }
    private suspend fun publishChanges(localId: String, projectId: String, baseline: Map<String, String>?) {
        if (baseline == null) return
        val workspace = checkpoints.ensureWorkspace(projectId)
        val paths = checkpoints.changedFiles(workspace, baseline)
        checkpoints.saveChangedPaths(projectId, paths)
        if (paths.isNotEmpty()) bus.emit(RuntimeEvent.FilesChanged(localId,
            checkpoints.buildChangeDetails(projectId, workspace, paths)))
    }
    @Volatile private var remoteId: String? = null
    private fun validateBinding(page: org.json.JSONObject, workerId: String, projectId: String) {
        if (page.optString("workerId") != workerId || page.optString("projectId") != projectId)
            throw WorkerFailure("INVALID_INPUT", "Native session binding changed")
    }
    override suspend fun stopSession(sessionId: String) {
        if (activeId != sessionId) return
        cancelRequested = true
        withContext(Dispatchers.IO) {
            val id = remoteId ?: return@withContext
            try {
                activeClient?.cancel(id)
                bus.emit(RuntimeEvent.RuntimeLog(sessionId, "PocketForge", "Cancelling; waiting for the phone worker to confirm termination"))
            }
            catch (error: Exception) {
                bus.emit(RuntimeEvent.RuntimeLog(sessionId, "PocketForge cancellation unconfirmed", error.message.orEmpty()))
            }
        }
    }

    override suspend fun stopActiveSession() { activeId?.let { stopSession(it) } }
    override suspend fun respondToApproval(request: ToolRequest, approved: Boolean) {
        throw WorkerFailure("INVALID_INPUT", "PocketForge tool execution is controlled by the authorized phone worker")
    }
}
