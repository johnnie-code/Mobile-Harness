package com.jarves.mh.pocketforge

import android.content.Context
import android.util.Log
import com.jarves.mh.data.ApiKeyVault
import com.jarves.mh.runtime.NativeSpawnProcess
import com.jarves.mh.runtime.RuntimeInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Connection settings for the PocketForge worker.
 *
 * The forge token is the whole authority on the other side, so it lives in the Keystore
 * vault beside the provider keys rather than in plain preferences. Everything else here
 * is bookkeeping an owner can see in the settings screen.
 */
data class PocketForgeConfig(
    val baseUrl: String,
    val token: String,
    val workerId: String,
    val workerName: String,
    val shell: Boolean = true,
    val git: Boolean = true,
    val build: Boolean = true,
    val browser: Boolean = false,
) {
    val isConfigured: Boolean
        get() = (baseUrl.startsWith("https://") || baseUrl.startsWith("http://")) && token.isNotBlank()

    /**
     * Accepts what an owner is likely to paste: the base URL, the MCP door (…/mcp) or the
     * REST root (…/api). The worker calls the worker endpoints itself, so those suffixes
     * are
     * stripped rather than producing a 404 the owner has to decode.
     */
    val endpoint: String
        get() = baseUrl.trim()
            .trimEnd('/')
            .removeSuffix("/mcp")
            .removeSuffix("/api")
            .trimEnd('/')

    fun capabilitiesJson(): JSONObject = JSONObject().apply {
        put("shell", shell)
        put("git", git)
        put("build", build)
        put("browser", browser)
    }

    companion object {
        private const val PREFERENCES = "pocketforge"
        private const val VAULT_ID = "pocketforge"
        private const val KEY_URL = "base_url"
        private const val KEY_WORKER_ID = "worker_id"
        private const val KEY_WORKER_NAME = "worker_name"
        private const val KEY_ENABLED = "enabled"

        private fun preferences(context: Context) =
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        fun load(context: Context): PocketForgeConfig {
            val stored = preferences(context)
            val workerId = stored.getString(KEY_WORKER_ID, null)
                ?: "android-${UUID.randomUUID().toString().take(8)}".also {
                    stored.edit().putString(KEY_WORKER_ID, it).apply()
                }
            val token = runCatching { ApiKeyVault(context).get(VAULT_ID) }.getOrNull().orEmpty()
            return PocketForgeConfig(
                baseUrl = stored.getString(KEY_URL, "").orEmpty(),
                token = token,
                workerId = workerId,
                workerName = stored.getString(KEY_WORKER_NAME, null) ?: "Mobile Harness",
            )
        }

        fun save(context: Context, baseUrl: String, token: String, workerName: String) {
            val trimmedUrl = baseUrl.trim().trimEnd('/')
            preferences(context).edit()
                .putString(KEY_URL, trimmedUrl)
                .putString(KEY_WORKER_NAME, workerName.trim().ifBlank { "Mobile Harness" })
                .apply()
            val vault = ApiKeyVault(context)
            if (token.isBlank()) vault.remove(VAULT_ID) else vault.put(VAULT_ID, token.trim())
        }

        fun isEnabled(context: Context): Boolean = preferences(context).getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, enabled: Boolean) {
            preferences(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        }
    }
}

/**
 * Turns this device into a PocketForge worker.
 *
 * The instance on the other side only keeps a ledger: this loop heartbeats, claims one
 * job at a time, runs it inside the same PRoot Ubuntu runtime the coding agents use, and
 * posts the result back. Jobs arrive as shell, git, build, browser or session work, so
 * an AI connected to PocketForge over MCP can drive the phone without an inbound port.
 */
class PocketForgeWorker(
    private val context: Context,
    private val config: PocketForgeConfig,
    private val installer: RuntimeInstaller,
    private val onState: (String) -> Unit = {},
) {
    @Volatile private var stopping = false

    fun stop() {
        stopping = true
    }

    suspend fun run() = withContext(Dispatchers.IO) {
        Log.i(TAG, "worker ${config.workerId} starting against ${config.endpoint}")
        onState("Connected to ${config.endpoint}")
        while (!stopping) {
            try {
                heartbeat(busy = false)
                val job = claim()
                if (job == null) {
                    delay(IDLE_MILLIS)
                    continue
                }
                execute(job)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "worker loop error", failure)
                onState(failure.message ?: "Connection problem, retrying")
                delay(RETRY_MILLIS)
            }
        }
        Log.i(TAG, "worker stopped")
        onState("Stopped")
    }

    private fun heartbeat(busy: Boolean) {
        request(
            "POST",
            "/api/workers/heartbeat",
            JSONObject().apply {
                put("id", config.workerId)
                put("name", config.workerName)
                put("platform", "android-${android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64"}")
                put("capabilities", config.capabilitiesJson())
                put("busy", busy)
            },
        )
    }

    private fun claim(): JSONObject? {
        val response = request("POST", "/api/workers/claim", JSONObject().put("workerId", config.workerId))
        return response.optJSONObject("job")
    }

    private fun execute(job: JSONObject) {
        val jobId = job.optString("id")
        val kind = job.optString("kind")
        val payload = job.optJSONObject("payload") ?: JSONObject()
        Log.i(TAG, "job $jobId ($kind) claimed")
        onState("Running $kind job")
        checkpoint(jobId, JSONObject().put("phase", "running").put("kind", kind))
        val startedAt = System.currentTimeMillis()
        var result = JSONObject()
        var error: String? = null
        try {
            val plan = plan(kind, payload)
            val exit = runInRuntime(plan, jobId)
            result = JSONObject().apply {
                put("exitCode", exit.code)
                put("stdout", exit.output)
                put("stderr", "")
                put("durationMs", System.currentTimeMillis() - startedAt)
                put("timedOut", exit.timedOut)
            }
            if (exit.timedOut) error = "command timed out"
            else if (exit.code != 0) error = "command exited with ${exit.code}"
        } catch (failure: Exception) {
            error = failure.message ?: "job failed"
            result = JSONObject().apply {
                put("exitCode", 1)
                put("stdout", "")
                put("stderr", error)
                put("durationMs", System.currentTimeMillis() - startedAt)
            }
        }
        complete(jobId, result, error)
        Log.i(TAG, "job $jobId ${if (error == null) "completed" else "failed: $error"}")
        onState(if (error == null) "Finished $kind job" else "Job failed: $error")
    }

    private data class JobPlan(val command: String, val projectSlug: String, val timeoutMillis: Long)

    /** A job becomes exactly one guest shell command, so the runtime stays the only executor. */
    private fun plan(kind: String, payload: JSONObject): JobPlan {
        val slug = payload.optString("projectSlug").ifBlank { DEFAULT_PROJECT_SLUG }
            .lowercase()
            .replace(Regex("[^a-z0-9-]"), "-")
            .trim('-')
            .take(63)
            .ifBlank { DEFAULT_PROJECT_SLUG }
        val timeout = payload.optLong("timeoutMs", DEFAULT_JOB_TIMEOUT_MILLIS)
            .coerceIn(5_000L, MAX_JOB_TIMEOUT_MILLIS)
        val command = when (kind) {
            "shell" -> payload.optString("command")
            "git" -> payload.optString("command").ifBlank { "git ${payload.optString("args")}" }
            "build" -> payload.optString("command").ifBlank {
                "./gradlew ${payload.optString("task").ifBlank { "assembleDebug" }}"
            }
            "session" -> sessionCommand(payload)
            "browser" -> throw IllegalStateException("this device does not advertise the browser capability")
            else -> throw IllegalStateException("unsupported job kind '$kind'")
        }
        if (command.isBlank()) throw IllegalStateException("a $kind job needs a command")
        return JobPlan(command, slug, timeout)
    }

    private fun sessionCommand(payload: JSONObject): String {
        val prompt = payload.optString("prompt").trim()
        if (prompt.isBlank()) throw IllegalStateException("a session job needs a prompt")
        val quoted = JSONObject.quote(prompt)
        return when (payload.optString("agent").ifBlank { "claude" }.lowercase()) {
            "claude" -> "claude -p $quoted --output-format json --max-turns 25"
            "deepseek" -> "dsh --profile headless -p $quoted"
            "antigravity" -> "agy -p $quoted"
            else -> throw IllegalStateException("unknown agent '${payload.optString("agent")}'")
        }
    }

    private data class Execution(val code: Int, val output: String, val timedOut: Boolean)

    private fun runInRuntime(plan: JobPlan, jobId: String): Execution {
        val installed = installer.installedRuntime()
        val workspace = File(context.filesDir, "workspaces/${plan.projectSlug}")
        val outputFile = File(context.cacheDir, "pocketforge-$jobId.log")
        val process = installer.process(
            installed.proot,
            installed.rootfs,
            workspace,
            emptyMap(),
            listOf("/bin/bash", "-lc", plan.command),
            guestWorkspacePath = "/workspace/${plan.projectSlug}",
            outputFile = outputFile,
        )
        val native = process as? NativeSpawnProcess
            ?: throw IllegalStateException("unsupported Android runtime process")
        val deadline = System.currentTimeMillis() + plan.timeoutMillis
        var timedOut = false
        while (process.isAlive) {
            if (stopping) {
                process.destroy()
                break
            }
            if (System.currentTimeMillis() > deadline) {
                timedOut = true
                process.destroyForcibly()
                break
            }
            Thread.sleep(200)
        }
        val code = runCatching { process.waitFor() }.getOrDefault(if (timedOut) 124 else 1)
        val output = runCatching { outputFile.readText() }.getOrDefault("").takeLast(MAX_OUTPUT_CHARS)
        return Execution(code, output, timedOut)
    }

    private fun checkpoint(jobId: String, checkpoint: JSONObject) {
        request(
            "POST",
            "/api/workers/jobs/$jobId/checkpoint",
            JSONObject().put("workerId", config.workerId).put("checkpoint", checkpoint),
        )
    }

    private fun complete(jobId: String, result: JSONObject, error: String?) {
        request(
            "POST",
            "/api/workers/jobs/$jobId/complete",
            JSONObject().apply {
                put("workerId", config.workerId)
                put("result", result)
                if (error != null) put("error", error)
            },
        )
    }

    /**
     * One HTTP call with a bearer token. A body that is not JSON is reported as text so a
     * proxy or an expired token produces a readable error instead of a parse crash.
     */
    private fun request(method: String, route: String, body: JSONObject? = null): JSONObject {
        val connection = (URL("${config.endpoint}$route").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer ${config.token}")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val reason = runCatching { JSONObject(text).optString("error") }.getOrNull()
                    ?.takeIf(String::isNotBlank)
                    ?: text.take(200).ifBlank { "HTTP $status" }
                throw IllegalStateException(reason)
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TAG = "PocketForgeWorker"
        const val IDLE_MILLIS = 3_000L
        const val RETRY_MILLIS = 5_000L
        const val DEFAULT_PROJECT_SLUG = "pocketforge"
        const val DEFAULT_JOB_TIMEOUT_MILLIS = 600_000L
        const val MAX_JOB_TIMEOUT_MILLIS = 3_600_000L
        const val MAX_OUTPUT_CHARS = 200_000
    }
}

/** Kept for callers that want the raw worker list without an MCP client. */
internal fun workersArray(raw: JSONObject): JSONArray = raw.optJSONArray("workers") ?: JSONArray()
