package com.jarves.mh.pocketforge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.jarves.mh.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** User-started only. A leased job is journaled before touching the native project system. */
class PocketforgeWorkerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var poller: Job? = null
    private var heartbeats: Job? = null
    private var ready = false
    private lateinit var settings: PocketforgeSettings
    private lateinit var journal: WorkerJournal
    private lateinit var ledger: DeviceLedger
    private var namespace = ""
    private lateinit var workerId: String
    private lateinit var client: PocketforgeClient
    private lateinit var model: com.jarves.mh.ui.MainViewModel

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        model = PhoneProjectHost.get(application)
        settings = PocketforgeSettings(this)
        ledger = try { DeviceLedger.at(filesDir) } catch (error: Exception) {
            status.value = "Stopped: device history could not be opened: ${error.message}"
            stopSelf(); return
        }
        val prefs = getSharedPreferences("pocketforge_worker", MODE_PRIVATE)
        workerId = prefs.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString("installation_id", it).commit())
        }
        installationId = workerId
        // Freeze connection settings for this run; never send an old job to a newly selected server.
        val endpoint = settings.endpoint
        val token = settings.token()
        client = PocketforgeClient({ endpoint }, { token })
        val origin = java.net.URL(endpoint).let { "${it.protocol}://${it.authority}" }
        namespace = java.security.MessageDigest.getInstance("SHA-256").digest(origin.toByteArray())
            .joinToString("") { "%02x".format(it) }
        journal = WorkerJournal(File(filesDir, "pocketforge-worker/$namespace"))
        try { ledger.interrupted("$namespace-") } catch (error: Exception) {
            status.value = "Stopped: device history could not be saved: ${error.message}"
            stopSelf(); return
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "PocketForge phone worker", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, PocketforgeWorkerService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(9812, NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("PocketForge phone worker")
            .setContentText("Authorized PocketForge jobs execute on this phone")
            .setContentIntent(open).addAction(0, "Stop", stop).setOngoing(true).build())
        ready = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("pocketforge_worker", MODE_PRIVATE)
        if (intent?.action == STOP) {
            prefs.edit().putBoolean("user_stopped", true).commit()
            poller?.cancel(); heartbeats?.cancel()
            status.value = "Phone worker stopped"
            stopSelf(); return START_NOT_STICKY
        }
        if (!ready) return START_NOT_STICKY
        if (WorkerExecutionState.quarantined.get() || (intent == null && prefs.getBoolean("user_stopped", false))) {
            stopSelf(); return START_NOT_STICKY
        }
        prefs.edit().putBoolean("user_stopped", false).commit()
        if (poller?.isActive == true) return START_STICKY
        fun rejected(http: Int) {
            prefs.edit().putBoolean("user_stopped", true).commit()
            status.value = if (http == 401) "Stopped: PocketForge token was rejected (401). Save a valid admin token."
                else "Stopped: worker API requires an admin/unscoped token (403). Scoped agent tokens cannot run this worker."
            poller?.cancel(); heartbeats?.cancel()
            stopSelf()
        }
        running.value = true
        status.value = "Starting phone worker ($workerId)"
        heartbeats = scope.launch {
            workerConnectionLoop(WORKER_HEARTBEAT_MS, { heartbeat(false) },
                { wait, error -> status.value = "Heartbeat reconnecting in ${wait / 1000}s: ${error.message}" }, ::rejected)
        }
        poller = scope.launch {
            try {
                workerConnectionLoop(3000, {
                    if (WorkerExecutionState.quarantined.get()) throw CancellationException("Worker quarantined")
                    // Only durable completions are resent; interrupted side effects are never replayed.
                    recover()
                    if (!ledger.accepting()) status.value = "Connected · not accepting new jobs"
                    else {
                        val job = client.workerPost("/api/workers/claim", JSONObject().put("workerId", workerId)).optJSONObject("job")
                        if (job != null) runJob(job)
                    }
                }, { wait, error -> status.value = "Reconnecting in ${wait / 1000}s: ${error.message}" }, ::rejected)
            } finally {
                heartbeats?.cancel()
                running.value = false
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun heartbeat(busy: Boolean) {
        client.workerPost("/api/workers/heartbeat", JSONObject().put("id", workerId)
            .put("name", "Mobile Harness Android").put("platform", "android").put("busy", !ledger.accepting() || activeTask.value != null || busy || model.state.value.let { (it.isRunning && it.agentKind != com.jarves.mh.model.AgentKind.POCKETFORGE) || it.projectTerminalRunning || it.androidBuildRunning })
            .put("capabilities", JSONObject().apply {
                listOf("projects", "shell", "git", "build", "browser").forEach { put(it, true) }
            }))
    }

    private fun failure(code: String, message: String, details: JSONObject? = null) = JSONObject().put("workerId", workerId)
        .put("error", message).put("result", (details ?: JSONObject()).put("ok", false)
            .put("error", JSONObject().put("code", code).put("message", message)))

    private fun sendCompletion(id: String, completion: JSONObject) {
        try { client.workerPost("/api/workers/jobs/$id/complete", completion) }
        catch (error: PocketforgeClient.PocketforgeException) {
            // An expired lease is terminal. Retain the tombstone and never execute again.
            if (error.httpStatus != 400) throw error
        }
        journal.acknowledge(id)
    }

    private fun recover() {
        for ((id, saved) in journal.pending()) {
            if (saved == "acknowledged") continue
            val completion = if (saved == "started") failure("INTERRUPTED", "Phone worker stopped after this job started; execution was not replayed")
                else JSONObject(saved)
            journal.finish(id, completion.toString())
            val key = "$namespace-$id"
            ledger.begin(key, id, JSONObject().put("operation", "recovery"), "PocketForge")
            ledger.result(key, completion)
            sendCompletion(id, completion)
        }
    }

    private class RemoteCancellation(val confirmed: Boolean) : Exception()
    private fun cancelledCompletion() = JSONObject().put("workerId", workerId)
        .put("result", JSONObject().put("cancelled", true)).put("error", "CANCELLED")

    private fun checkpoint(id: String, phase: String): Boolean {
        val response = try {
            client.workerPost("/api/workers/jobs/$id/checkpoint", JSONObject().put("workerId", workerId)
                .put("checkpoint", JSONObject().put("phase", ledger.rows("tasks").firstOrNull { it.optString("key") == "$namespace-$id" }?.optString("status", phase) ?: phase)))
        } catch (error: PocketforgeClient.PocketforgeException) {
            if (error.httpStatus == 400) throw WorkerFailure("INTERRUPTED", "Job lease was lost; native execution was stopped")
            throw error
        }
        return response.optJSONObject("job")?.optBoolean("cancelRequested", false) == true
    }

    private suspend fun runJob(job: JSONObject) = coroutineScope {
        val id = job.getString("id")
        if (job.optString("kind") != "project" || job.optString("targetWorkerId") != workerId ||
            job.optString("workerId") != workerId || job.optString("status") != "leased")
            throw WorkerFailure("INVALID_INPUT", "Server returned a job not leased to this worker")
        if (!journal.begin(id)) {
            // Recovery owns any durable completion; never send a second result for a duplicate claim.
            return@coroutineScope
        }
        val payload = job.optJSONObject("payload") ?: JSONObject()
        val key = "$namespace-$id"
        val agent = job.optString("agentId", payload.optString("agent", "PocketForge"))
        activeTask.value = key
        status.value = "Executing $id"
        val completion = try {
            val timeout = if (payload.optString("operation") == "capability.invoke")
                capabilityTimeout(payload).coerceAtMost(WORKER_WATCHDOG_MS) else WORKER_WATCHDOG_MS
            boundedWorkerExecution(timeout) {
                ledger.begin(key, id, payload, agent)
                currentCoroutineContext().ensureActive()
                validateWorkerPayload(payload)
                if (job.optBoolean("cancelRequested", false)) throw RemoteCancellation(true)
                currentCoroutineContext().ensureActive()
                // Confirm lease ownership before the first native side effect.
                if (checkpoint(id, "starting")) throw RemoteCancellation(true)
                model.phoneSnapshot(ledger, key, payload)
                if (checkpoint(id, "prepared")) throw RemoteCancellation(true)
                ledger.event(key, "executing")
                val result = coroutineScope {
                    val executor = async(Dispatchers.Main.immediate) {
                        currentCoroutineContext().ensureActive()
                        model.executePhoneProject(payload) { process ->
                            currentCoroutineContext().ensureActive()
                            if (ledger.control(key) == "cancel") throw RemoteCancellation(process == null || model.stopPhoneJob(payload.optString("projectId")))
                            if (ledger.control(key) == "pause") {
                                val native = process as? com.jarves.mh.runtime.NativeSpawnProcess
                                if (process != null && native == null) throw WorkerFailure("UNSUPPORTED", "Cannot safely pause this process")
                                native?.pauseWorker(true)
                                try {
                                    ledger.event(key, "paused")
                                    while (ledger.control(key) == "pause") delay(200)
                                } finally { if (native?.isAlive == true) native.pauseWorker(false) }
                                if (ledger.control(key) == "cancel") throw RemoteCancellation(process == null || model.stopPhoneJob(payload.optString("projectId")))
                                ledger.event(key, "executing")
                            }
                        }
                    }
                    val checkpointer = launch {
                        var ticks = 0
                        while (isActive) {
                            delay(1000)
                            val state = model.state.value
                            val tail = if (payload.optString("operation").startsWith("agent.")) state.messages.lastOrNull()?.text.orEmpty().takeLast(8192) else state.projectTerminalLiveOutput.takeLast(8192)
                            val phase = ledger.rows("tasks").first { it.optString("key") == key }.optString("status")
                            if (ticks++ % 3 == 0) ledger.event(key, phase, tail)
                            if (ledger.control(key) == "cancel") throw RemoteCancellation(model.stopPhoneJob(payload.optString("projectId")))
                            if (ticks % 15 == 0 && checkpoint(id, "executing")) {
                                val confirmed = model.stopPhoneJob(job.getJSONObject("payload").optString("projectId"))
                                throw RemoteCancellation(confirmed)
                            }

                        }
                    }
                    try { executor.await() } finally { checkpointer.cancelAndJoin() }
                }
                if (payload.optString("operation") == "build") runCatching { model.capturePhoneBuild(payload.optString("projectId"), agent) }
                    .onFailure { result.put("artifactWarning", it.message) }
                if (payload.optString("operation").startsWith("preview.")) runCatching {
                    val output = File(cacheDir, "preview-result.json").apply { writeText(result.toString(2)) }
                    ledger.capture(output, payload.optString("projectId"), agent, payload.optString("operation"))
                }.onFailure { result.put("artifactWarning", it.message) }
                currentCoroutineContext().ensureActive()
                JSONObject().put("workerId", workerId).put("result", boundWorkerResult(result))
            }
        } catch (cancelled: RemoteCancellation) {
            if (cancelled.confirmed) cancelledCompletion()
            else failure("INTERRUPTED", "Cancellation requested but native termination could not be confirmed")
        } catch (cancelled: CancellationException) {
            // Leave the started marker durable; recovery reports INTERRUPTED, never re-executes.
            throw cancelled
        } catch (error: Exception) {
            failure((error as? WorkerFailure)?.code ?: "EXECUTION_FAILED", error.message ?: "Phone execution failed", (error as? WorkerFailure)?.details)
        }
        journal.finish(id, completion.toString())
        activeTask.value = null
        sendCompletion(id, completion)
        // Persist UI history after replying: a stalled ledger must not hold the network completion.
        runCatching { ledger.result(key, completion) }
        status.value = if (WorkerExecutionState.quarantined.get())
            "Stopped after execution timeout; restart the app before accepting more jobs"
        else "Connected · waiting for phone project jobs ($workerId)"
    }

    override fun onDestroy() {
        scope.cancel()
        if (::ledger.isInitialized) runCatching { ledger.interrupted("$namespace-") }.onFailure {
            status.value = "Stopped: device history could not be saved: ${it.message}"
        }
        activeTask.value = null
        running.value = false
        super.onDestroy()
    }

    companion object {
        fun discovery(model: com.jarves.mh.ui.MainViewModel, accepting: Boolean): JSONObject = JSONObject()
            .put("workerId", installationId).put("protocol", "pocketforge-project-v1").put("accepting", accepting).put("running", isRunning.value)
            .put("runtime", model.phoneWorkerRuntimeInfo())
            .put("installedStacks", org.json.JSONArray(model.state.value.installedDevStacks.map { it.name }))
            .put("selectedAgent", model.state.value.agentKind.stableId)
            .put("installedAgents", JSONObject(model.state.value.installedAgentVersions.mapKeys { it.key.stableId }))
            .put("busy", model.state.value.let { (it.isRunning && it.agentKind != com.jarves.mh.model.AgentKind.POCKETFORGE) || it.projectTerminalRunning || it.androidBuildRunning })
            .put("operations", org.json.JSONArray(listOf("capability.list", "capability.invoke", "list", "create", "open", "files.list", "files.read", "files.write", "files.delete", "files.rename", "terminal", "git", "build", "preview.start", "preview.status", "preview.request", "preview.stop", "agent.start", "agent.status", "agent.stop")))
            .put("limits", JSONObject().put("concurrency", 1).put("timeoutMs", 600000).put("fileBytes", 262144)
                .put("outputTailChars", 65536).put("vaultFileBytes", 268435456).put("rollbackBytes", 8388608).put("rollbackProjectBytes", 33554432).put("rollbackTotalBytes", 67108864))
            .put("pause", "Before execution or running terminal/git/build process groups; lease renewed while paused")
            .put("recovery", "No automatic replay of interrupted side effects; persisted results resent; file before-images can be restored")
        private const val CHANNEL = "pocketforge-worker"
        const val STOP = "com.jarves.mh.pocketforge.STOP_WORKER"
        @Volatile private var installationId = "Start worker to register this installation"
        private val activeTask = MutableStateFlow<String?>(null)
        val currentTask = activeTask.asStateFlow()
        private val status = MutableStateFlow("Phone worker stopped")
        private val running = MutableStateFlow(false)
        val workerStatus = status.asStateFlow()
        val isRunning = running.asStateFlow()
    }
}
