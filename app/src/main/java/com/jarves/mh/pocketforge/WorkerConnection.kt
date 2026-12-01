package com.jarves.mh.pocketforge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

internal const val WORKER_HEARTBEAT_MS = 10_000L
internal fun reconnectDelayMillis(attempt: Int): Long =
    (2_000L shl (attempt.coerceAtLeast(1) - 1).coerceAtMost(5)).coerceAtMost(60_000L)

/** Independent loops share policy, never a request or a reconnect timer. */
internal suspend fun workerConnectionLoop(
    interval: Long,
    request: suspend () -> Unit,
    onRetry: (Long, Exception) -> Unit,
    onRejected: (Int) -> Unit,
    pause: suspend (Long) -> Unit = { delay(it) },
) {
    var attempt = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        try {
            request()
            attempt = 0
            pause(interval)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val http = (error as? PocketforgeClient.PocketforgeException)?.httpStatus
            if (http == 401 || http == 403) { onRejected(http); return }
            val wait = reconnectDelayMillis(++attempt)
            onRetry(wait, error)
            pause(wait)
        }
    }
}
