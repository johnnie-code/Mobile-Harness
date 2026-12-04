package com.jarves.mh.pocketforge

import com.jarves.mh.capabilities.Capability
import com.jarves.mh.capabilities.CapabilityRegistry
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class WorkerExecutionTest {
    private fun registry(calls: AtomicInteger = AtomicInteger()) = CapabilityRegistry().apply {
        register(Capability("phone.echo", "Echo text", CapabilityRegistry.schema("text" to "string")) {
            calls.incrementAndGet(); JSONObject().put("text", it.getString("text"))
        })
    }
    private fun request(name: String = "phone.echo", args: JSONObject = JSONObject().put("text", "hello")) =
        JSONObject().put("operation", "capability.invoke").put("name", name).put("arguments", args)

    @Test fun unknownOperationFailsBeforeProjectResolution() {
        for (operation in listOf("missing", "capability.missing")) {
            val e = runCatching { validateWorkerPayload(JSONObject().put("operation", operation)) }.exceptionOrNull() as WorkerFailure
            assertEquals("UNSUPPORTED", e.code)
            assertTrue(e.message!!.contains(operation))
        }
    }
    @Test fun discoveryMatchesServerShapeAndOnlyAdvertisesRegisteredHandlers() {
        val output = WorkerCapabilities { registry() }.list()
        assertFalse(output.has("tools"))
        assertTrue(output.get("version") is String)
        val rows = output.getJSONArray("capabilities")
        assertEquals(1, rows.length())
        val row = rows.getJSONObject(0)
        assertTrue(Regex("^[a-z0-9._-]{1,128}$").matches(row.getString("name")))
        assertEquals("phone.echo", row.getString("name"))
        assertEquals("Echo text", row.getString("description"))
        assertEquals("project", row.getString("scope"))
        assertEquals("object", row.getJSONObject("params").getString("type"))
        assertEquals("string", row.getJSONObject("params").getJSONObject("properties").getJSONObject("text").getString("type"))
    }
    @Test fun invalidCapabilityNamesCannotBeAdvertised() {
        for (name in listOf("", "Upper", "with space", "a".repeat(129), "slash/name")) {
            assertTrue(runCatching { CapabilityRegistry().register(Capability(name, "bad", CapabilityRegistry.schema()) { JSONObject() }) }.isFailure)
        }
        CapabilityRegistry().register(Capability("a._-09", "valid", CapabilityRegistry.schema()) { JSONObject() })
    }
    @Test fun invocationRoutesToAdvertisedExecutionPath() = runBlocking {
        val calls = AtomicInteger()
        val adapter = WorkerCapabilities { registry(calls) }
        val name = adapter.list().getJSONArray("capabilities").getJSONObject(0).getString("name")
        val result = adapter.invoke(request(name))
        assertTrue(result.getBoolean("ok"))
        assertEquals("hello", result.getJSONObject("result").getString("text"))
        assertEquals(1, calls.get())
    }
    @Test fun staleUnknownNameReturnsRequiredEnvelopeWithoutDispatch() = runBlocking {
        val calls = AtomicInteger()
        val result = WorkerCapabilities { registry(calls) }.invoke(request("stale.name"))
        assertFalse(result.getBoolean("ok"))
        assertEquals("UNKNOWN_CAPABILITY", result.getJSONObject("error").getString("code"))
        assertTrue(result.getJSONObject("error").getString("message").contains("stale.name"))
        assertEquals(0, calls.get())
    }
    @Test fun serializedUtf8ArgumentsAreCappedBeforeRegistryInitialization() = runBlocking {
        val calls = AtomicInteger()
        val payload = request(args = JSONObject().put("text", "界".repeat(22000)))
        val e = runCatching { WorkerCapabilities { calls.incrementAndGet(); registry() }.invoke(payload) }.exceptionOrNull() as WorkerFailure
        assertEquals("INVALID_INPUT", e.code)
        assertEquals(0, calls.get())
        assertTrue(runCatching { validateWorkerPayload(payload) }.isFailure)
    }
    @Test fun exactSerializedArgumentBoundaryIsAccepted() = runBlocking {
        val args = JSONObject().put("text", "x".repeat(65525))
        assertEquals(65536, args.toString().toByteArray(Charsets.UTF_8).size)
        assertTrue(WorkerCapabilities { registry() }.invoke(request(args = args)).getBoolean("ok"))
        val e = runCatching {
            WorkerCapabilities { registry() }.invoke(request(args = JSONObject().put("text", "x".repeat(65526))))
        }.exceptionOrNull() as WorkerFailure
        assertEquals("INVALID_INPUT", e.code)
    }
    @Test fun deadlineBoundsAndDefaultAreValidated() {
        assertEquals(30000L, capabilityTimeout(JSONObject()))
        for (timeout in listOf(1000L, 3600000L)) validateWorkerPayload(request().put("timeoutMs", timeout))
        for (timeout in listOf<Any>(999, 3600001, 1000.5, "1000", JSONObject.NULL)) {
            val e = runCatching { validateWorkerPayload(request().put("timeoutMs", timeout)) }.exceptionOrNull() as WorkerFailure
            assertEquals("INVALID_INPUT", e.code)
        }
    }
    @Test fun invocationDeadlineCompletesEvenForNonCancellableHandler() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val r = CapabilityRegistry().apply {
            register(Capability("hung", "Hang", CapabilityRegistry.schema()) { withContext(NonCancellable) { release.await() }; JSONObject() })
        }
        try {
            val e = withTimeout(2500) { runCatching { WorkerCapabilities { r }.invoke(request("hung", JSONObject()).put("timeoutMs", 1000)) }.exceptionOrNull() } as WorkerFailure
            assertEquals("TIMEOUT", e.code)
        } finally { release.complete(Unit); WorkerExecutionState.quarantined.set(false) }
    }
    @Test fun watchdogDoesNotWaitForBlockedExecutorOrDoubleComplete() = runBlocking {
        val release = CountDownLatch(1)
        val exited = CountDownLatch(1)
        val completions = AtomicInteger()
        val timeouts = AtomicInteger()
        try {
            val e = withTimeout(2000) {
                runCatching {
                    boundedWorkerExecution(50, { timeouts.incrementAndGet() }) {
                        try { release.await(5, TimeUnit.SECONDS); "late" } finally { exited.countDown() }
                    }
                }.onFailure { completions.incrementAndGet() }.exceptionOrNull()
            } as WorkerFailure
            assertEquals("TIMEOUT", e.code)
            assertEquals(1, timeouts.get())
            release.countDown()
            assertTrue(exited.await(1, TimeUnit.SECONDS))
            assertEquals(1, completions.get())
        } finally { release.countDown() }
    }
    @Test fun normalExecutionReturnsOnceWithoutWatchdog() = runBlocking {
        val timeouts = AtomicInteger()
        assertEquals("ok", boundedWorkerExecution(1000, { timeouts.incrementAndGet() }) { "ok" })
        assertEquals(0, timeouts.get())
    }
    @Test fun executorOwnDeadlineBecomesCompletionFailure() = runBlocking {
        val e = runCatching {
            boundedWorkerExecution<String>(1000, {}) { withTimeout(20) { delay(10000); "late" } }
        }.exceptionOrNull() as WorkerFailure
        assertEquals("TIMEOUT", e.code)
    }
    @Test fun executorCancellationDoesNotEscapeAsWorkerShutdown() = runBlocking {
        val e = runCatching {
            boundedWorkerExecution<String>(1000, {}) { throw CancellationException("executor stopped") }
        }.exceptionOrNull() as WorkerFailure
        assertEquals("INTERRUPTED", e.code)
    }
    @Test fun executorFailureIsPreserved() = runBlocking {
        val e = runCatching { boundedWorkerExecution<String>(1000) { throw WorkerFailure("BUSY", "busy") } }.exceptionOrNull() as WorkerFailure
        assertEquals("BUSY", e.code)
    }
}
