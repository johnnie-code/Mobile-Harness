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

/** Heartbeat cadence. The server marks a worker offline after 30s, so this must stay well under it. */
internal const val WORKER_HEARTBEAT_MS = 10_000L

/** Reconnect backoff: 2s, 4s, 8s, capped at a minute. Pure so it can be unit-tested. */
internal fun reconnectDelayMillis(attempt: Int): Long =
    (2_000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(60_000L)

/** User-started only. A leased job is journaled before touching the native project system. */
class PocketforgeWorkerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var poller: Job? = null
    private var heartbeats: Job? = null
    private lateinit var settings: PocketforgeSettings
    private lateinit var journal: WorkerJournal
    private lateinit var workerId: String
    private lateinit var client: PocketforgeClient
    private lateinit var model: com.jarves.mh.ui.MainViewModel

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        model = PhoneProjectHost.get(application)
        settings = PocketforgeSettings(this)
        val prefs = getSharedPreferences("pocketforge_worker", MODE_PRIVATE)
        workerId = prefs.getString("installation_id", null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString("installation_id", it).commit())
        }
        // Freeze connection settings for this run; never send an old job to a newly selected server.
        val endpoint = settings.endpoint
        val token = settings.token()
        client = PocketforgeClient({ endpoint }, { token })
        val origin = java.net.URL(endpoint).let { "${it.protocol}://${it.authority}" }
        val namespace = java.security.MessageDigest.getInstance("SHA-256").digest(origin.toByteArray())
            .joinToString("") { "%02x".format(it) }
        journal = WorkerJournal(File(filesDir, "pocketforge-worker/$namespace"))
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "PocketForge phone worker", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, PocketforgeWorkerService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(9812, NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("PocketForge phone worker")
            .setContentText("Authorized PocketForge jobs execute on this phone")
            .setContentIntent(open).addAction(0, "Stop", stop).setOngoing(true).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = getSharedPreferences("pocketforge_worker", MODE_PRIVATE)
        if (intent?.action == STOP) {
            prefs.edit().putBoolean("user_stopped", true).apply()
            stopSelf()
            return START_NOT_STICKY
        }
        // A null intent means Android restarted the process after a kill: respect an explicit stop.
        if (intent == null && prefs.getBoolean("user_stopped", false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        prefs.edit().putBoolean("user_stopped", false).apply()
        if (poller?.isActive == true) return START_STICKY
        heartbeats = scope.launch {
            // Runs independently of job execution: a long build must never look like a dead phone.
            while (isActive) {
                runCatching { heartbeat(false) }
                delay(WORKER_HEARTBEAT_MS)
            }
        }
        poller = scope.launch {
            var attempt = 0
            while (isActive) {
                try {
                    status.value = "Starting phone worker ($workerId)"
                    recover()
                    attempt = 0
                    while (isActive) {
                        val job = client.workerPost("/api/workers/claim", JSONObject().put("workerId", workerId)).optJSONObject("job")
                        if (job == null) { delay(3000); continue }
                        runJob(job)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val http = (error as? PocketforgeClient.PocketforgeException)?.httpStatus
                    if (http == 401 || http == 403) {
                        status.value = if (http == 401)
                            "Stopped: PocketForge token was rejected (401). Save a valid admin token."
                        else
                            "Stopped: worker API requires an admin/unscoped token (403). Scoped agent tokens cannot run this worker."
                        // Credentials will not fix themselves, and sticky restart would loop on them.
                        prefs.edit().putBoolean("user_stopped", true).apply()
                        break
                    }
                    attempt++
                    val wait = reconnectDelayMillis(attempt)
                    status.value = "Reconnecting in ${wait / 1000}s: ${error.message ?: error.javaClass.simpleName}"
                    delay(wait)
                }
            }
            running.value = false
            stopSelf()
        }
        running.value = true
        return START_STICKY
    }

    private fun heartbeat(busy: Boolean) {
        client.workerPost("/api/workers/heartbeat", JSONObject().put("id", workerId)
            .put("name", "Mobile Harness Android").put("platform", "android").put("busy", busy || model.state.value.let { (it.isRunning && it.agentKind != com.jarves.mh.model.AgentKind.POCKETFORGE) || it.projectTerminalRunning || it.androidBuildRunning })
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
            sendCompletion(id, completion)
        }
    }

    private class RemoteCancellation(val confirmed: Boolean) : Exception()
    private fun cancelledCompletion() = JSONObject().put("workerId", workerId)
        .put("result", JSONObject().put("cancelled", true)).put("error", "CANCELLED")

    private fun checkpoint(id: String, phase: String): Boolean {
        val response = try {
            client.workerPost("/api/workers/jobs/$id/checkpoint", JSONObject().put("workerId", workerId)
                .put("checkpoint", JSONObject().put("phase", phase)))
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
            sendCompletion(id, failure("INTERRUPTED", "Job already started on this installation; duplicate execution suppressed"))
            return@coroutineScope
        }
        if (job.optBoolean("cancelRequested", false)) {
            val cancelled = cancelledCompletion()
            journal.finish(id, cancelled.toString())
            sendCompletion(id, cancelled)
            return@coroutineScope
        }
        status.value = "Executing $id"
        val completion = try {
            heartbeat(true)
            // Confirm lease ownership before the first native side effect.
            if (checkpoint(id, "starting")) throw RemoteCancellation(true)
            val result = coroutineScope {
                val executor = async(Dispatchers.Main.immediate) {
                    val payload = job.getJSONObject("payload")
                    validateWorkerPayload(payload)
                    model.executePhoneProject(payload)
                }
                val checkpointer = launch {
                    delay(15000)
                    while (isActive) {
                        val started = android.os.SystemClock.elapsedRealtime()
                        if (checkpoint(id, "executing")) {
                            val confirmed = model.stopPhoneJob(job.getJSONObject("payload").optString("projectId"))
                            throw RemoteCancellation(confirmed)
                        }
                        delay((15000 - (android.os.SystemClock.elapsedRealtime() - started)).coerceAtLeast(1))
                    }
                }
                try { executor.await() } finally { checkpointer.cancelAndJoin() }
            }
            JSONObject().put("workerId", workerId).put("result", boundWorkerResult(result))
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
        sendCompletion(id, completion)
        status.value = "Connected · waiting for phone project jobs ($workerId)"
    }

    override fun onDestroy() {
        scope.cancel()
        running.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "pocketforge-worker"
        const val STOP = "com.jarves.mh.pocketforge.STOP_WORKER"
        private val status = MutableStateFlow("Phone worker stopped")
        private val running = MutableStateFlow(false)
        val workerStatus = status.asStateFlow()
        val isRunning = running.asStateFlow()
    }
}
