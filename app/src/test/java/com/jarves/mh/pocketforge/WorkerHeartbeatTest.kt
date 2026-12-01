package com.jarves.mh.pocketforge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerHeartbeatTest {
    @Test
    fun `reconnect backoff doubles and caps at a minute`() {
        assertEquals(2_000L, reconnectDelayMillis(1))
        assertEquals(4_000L, reconnectDelayMillis(2))
        assertEquals(8_000L, reconnectDelayMillis(3))
        assertEquals(16_000L, reconnectDelayMillis(4))
        assertEquals(32_000L, reconnectDelayMillis(5))
        assertEquals(60_000L, reconnectDelayMillis(6))
        assertEquals(60_000L, reconnectDelayMillis(50))
    }

    @Test
    fun `degenerate attempts stay sane`() {
        assertEquals(2_000L, reconnectDelayMillis(0))
        assertEquals(2_000L, reconnectDelayMillis(-3))
    }

    @Test
    fun `heartbeat beats well inside the server offline window`() {
        assertTrue(WORKER_HEARTBEAT_MS * 3 <= 30_000L)
    }
}
