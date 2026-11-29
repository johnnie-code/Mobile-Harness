package com.jarves.mh.pocketforge

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkerClientTest {
    @Test fun workerUsesOriginBearerAndExactJsonWithoutMcpEnvelope() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{\"job\":null}"))
            val client = PocketforgeClient({ server.url("/mcp").toString() }, { "admin-token" })
            assertTrue(client.workerPost("/api/workers/claim", JSONObject().put("workerId", "phone-1")).isNull("job"))
            val request = server.takeRequest()
            assertEquals("/api/workers/claim", request.path)
            assertEquals("Bearer admin-token", request.getHeader("Authorization"))
            val body = JSONObject(request.body.readUtf8())
            assertEquals("phone-1", body.getString("workerId"))
            assertFalse(body.has("jsonrpc"))
        }
    }
    @Test fun forbiddenAndTransientWorkerPostsAreNotRetried() {
        for (status in listOf(400, 401, 403, 503)) MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(status))
            val client = PocketforgeClient({ server.url("/mcp").toString() }, { "token" })
            try { client.workerPost("/api/workers/claim", JSONObject()); fail("Expected HTTP failure") }
            catch (error: PocketforgeClient.PocketforgeException) { assertEquals(status, error.httpStatus) }
            assertEquals(1, server.requestCount)
        }
    }
}
