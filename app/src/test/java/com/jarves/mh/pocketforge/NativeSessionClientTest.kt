package com.jarves.mh.pocketforge

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeSessionClientTest {
    @Test fun nativeSessionRequestsKeepBindingAndIdempotencyKey() {
        MockWebServer().use { server ->
            val client = PocketforgeSessionClient(server.url("/mcp").toString(), "admin")
            server.enqueue(MockResponse().setResponseCode(201).setBody("""{"sessionId":"s1","workerId":"w1","projectId":"p1"}"""))
            assertEquals("s1", client.create("w1", "p1").getString("sessionId"))
            val create = server.takeRequest()
            assertEquals("/api/native-sessions", create.path)
            assertEquals("Bearer admin", create.getHeader("Authorization"))
            assertEquals("p1", JSONObject(create.body.readUtf8()).getString("projectId"))
            repeat(2) {
                server.enqueue(MockResponse().setResponseCode(202).setBody("""{"turnId":"t1","status":"queued"}"""))
                client.turn("s1", "hello", "same-request-id")
                val turn = server.takeRequest()
                assertEquals("/api/native-sessions/s1/turns", turn.path)
                assertEquals("same-request-id", JSONObject(turn.body.readUtf8()).getString("requestId"))
            }
            server.enqueue(MockResponse().setBody("""{"events":[],"messages":[],"nextCursor":17}"""))
            client.poll("s1", 17)
            val poll = server.takeRequest()
            assertEquals("GET", poll.method)
            assertEquals("/api/native-sessions/s1?after=17", poll.path)
            server.enqueue(MockResponse().setResponseCode(202).setBody("""{"status":"cancelling"}"""))
            assertEquals("cancelling", client.cancel("s1").getString("status"))
            assertEquals("/api/native-sessions/s1/cancel", server.takeRequest().path)
        }
    }
    @Test fun unsupportedAndForbiddenServersDoNotFallBack() {
        for (status in listOf(401, 403, 404, 405)) MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(status))
            val client = PocketforgeSessionClient(server.url("/mcp").toString(), "admin")
            try { client.create("w1", "p1"); fail("Expected native capability/auth failure") }
            catch (error: PocketforgeClient.PocketforgeException) {
                assertEquals(status, error.httpStatus)
                assertTrue(error.message!!.contains(if (status in listOf(404, 405)) "does not support native sessions" else "token"))
            }
            assertEquals(1, server.requestCount)
        }
    }
}
