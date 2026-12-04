package com.jarves.mh.pocketforge

import com.jarves.mh.capabilities.CapabilityRegistry
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

// Reserve 20 seconds for the completion connection/read within the 60-second lease.
internal const val WORKER_WATCHDOG_MS = 35_000L

/** A timed-out native side effect may still be running. Only a process restart clears this. */
internal object WorkerExecutionState { val quarantined = java.util.concurrent.atomic.AtomicBoolean(false) }

/** No structured join on the executor: even blocking/NonCancellable code cannot hold the reply. */
internal suspend fun <T> boundedWorkerExecution(
    timeoutMs: Long,
    onTimeout: () -> Unit = { WorkerExecutionState.quarantined.set(true) },
    execute: suspend () -> T
): T {
    val executorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val result = executorScope.async { execute() }
    try {
        val completed = withTimeoutOrNull(timeoutMs) { Box(result.await()) } ?: run {
            onTimeout()
            throw WorkerFailure("TIMEOUT", "Phone execution exceeded ${timeoutMs}ms; outcome may be unknown")
        }
        return completed.value
    } catch (cancelled: CancellationException) {
        // Cancellation of this worker is recovered from the journal. An executor's own
        // timeout/cancellation, however, must become a completion while the worker is alive.
        currentCoroutineContext().ensureActive()
        onTimeout()
        throw WorkerFailure(if (cancelled is TimeoutCancellationException) "TIMEOUT" else "INTERRUPTED",
            "Phone executor cancelled before returning a result")
    } finally {
        executorScope.cancel()
    }
}
private data class Box<T>(val value: T)

/** Phone transport adapter. Discovery and invocation use the very same registry. */
internal class WorkerCapabilities(private val registry: () -> CapabilityRegistry) {
    fun list(): JSONObject {
        val tools = registry().tools()
        val capabilities = JSONArray()
        for (i in 0 until tools.length()) {
            val tool = tools.getJSONObject(i)
            capabilities.put(JSONObject().put("name", tool.getString("name"))
                .put("description", tool.getString("description"))
                .put("params", tool.getJSONObject("inputSchema")).put("scope", "project"))
        }
        return JSONObject().put("capabilities", capabilities).put("version", "pf12")
    }

    suspend fun invoke(payload: JSONObject): JSONObject {
        val name = payload.getString("name")
        val args = payload.optJSONObject("arguments") ?: JSONObject()
        if (args.toString().toByteArray(Charsets.UTF_8).size > 65536)
            throw WorkerFailure("INVALID_INPUT", "Capability arguments exceed 64 KiB")
        val timeout = capabilityTimeout(payload)
        return boundedWorkerExecution(timeout) {
            val r = registry()
            currentCoroutineContext().ensureActive()
            if (!r.contains(name)) JSONObject().put("ok", false).put("error", JSONObject()
                .put("code", "UNKNOWN_CAPABILITY").put("message", "Unknown capability: $name"))
            else r.invoke(name, args)
        }
    }
}

internal fun capabilityTimeout(payload: JSONObject): Long {
    val value = payload.opt("timeoutMs") ?: return 30000L
    if (value !is Number || value.toDouble() != value.toLong().toDouble() || value.toLong() !in 1000L..3600000L)
        throw WorkerFailure("INVALID_INPUT", "timeoutMs must be an integer in 1000..3600000")
    return value.toLong()
}
