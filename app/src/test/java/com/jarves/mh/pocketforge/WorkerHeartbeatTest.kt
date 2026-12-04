package com.jarves.mh.pocketforge

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class WorkerHeartbeatTest {
    @Test fun `backoff doubles caps and handles invalid attempts`() {
        assertEquals(listOf(2000L, 4000L, 8000L, 16000L, 32000L, 60000L, 60000L), (1..7).map(::reconnectDelayMillis))
        assertEquals(2000L, reconnectDelayMillis(Int.MIN_VALUE))
        assertEquals(60000L, reconnectDelayMillis(Int.MAX_VALUE))
        assertEquals(10000L, WORKER_HEARTBEAT_MS)
    }

    @Test fun `heartbeat continues while execution is suspended`() = runBlocking {
        val executing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val job = launch { executing.complete(Unit); release.await() }
        executing.await()
        var beats = 0
        val heartbeat = launch {
            workerConnectionLoop(WORKER_HEARTBEAT_MS, { beats++ }, { _, _ -> fail() }, { fail() }, {
                if (beats == 4) throw CancellationException("Test complete")
                yield()
            })
        }
        heartbeat.join()
        assertEquals(4, beats)
        assertTrue(job.isActive)
        release.complete(Unit); job.join()
    }

    @Test fun `transient failures back off and success resets retry`() = runBlocking {
        val waits = mutableListOf<Long>()
        var calls = 0
        workerConnectionLoop(10000, {
            calls++
            if (calls in listOf(1, 2, 3, 5)) throw java.io.IOException("offline")
            if (calls == 6) throw PocketforgeClient.PocketforgeException("rejected", 401)
        }, { _, _ -> }, { assertEquals(401, it) }, { waits.add(it) })
        assertEquals(listOf(2000L, 4000L, 8000L, 10000L, 2000L), waits)
    }

    @Test fun `authentication rejection ends either loop without retry`() = runBlocking {
        for (http in listOf(401, 403)) {
            var calls = 0
            var rejected = 0
            workerConnectionLoop(10000, {
                calls++; throw PocketforgeClient.PocketforgeException("denied", http)
            }, { _, _ -> fail("Must not retry rejected credentials") }, { rejected = it }, { fail() })
            assertEquals(1, calls)
            assertEquals(http, rejected)
        }
    }
}
