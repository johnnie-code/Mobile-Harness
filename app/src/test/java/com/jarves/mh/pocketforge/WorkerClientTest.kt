package com.jarves.mh.pocketforge

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class WorkerClientTest {
    @Test fun workerUsesOriginBearerAndExactJsonWithoutMcpEnvelope() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var requestPath = ""
        var auth = ""
        var body = ""
        server.createContext("/") { exchange ->
            requestPath = exchange.requestURI.path
            auth = exchange.requestHeaders.getFirst("Authorization")
            body = exchange.requestBody.bufferedReader().readText()
            val response = "{\"job\":null}".toByteArray()
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val client = PocketforgeClient({ "http://127.0.0.1:${server.address.port}/mcp" }, { "admin-token" })
            val response = client.workerPost("/api/workers/claim", JSONObject().put("workerId", "phone-1"))
            assertTrue(response.isNull("job"))
            assertEquals("/api/workers/claim", requestPath)
            assertEquals("Bearer admin-token", auth)
            assertEquals("phone-1", JSONObject(body).getString("workerId"))
            assertFalse(JSONObject(body).has("jsonrpc"))
        } finally { server.stop(0) }
    }
    @Test fun forbiddenAndTransientWorkerPostsAreNotRetried() {
        for (status in listOf(400, 401, 403, 503)) {
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            var requests = 0
            server.createContext("/") { exchange ->
                requests++
                exchange.sendResponseHeaders(status, -1)
                exchange.close()
            }
            server.start()
            try {
                val client = PocketforgeClient({ "http://127.0.0.1:${server.address.port}/mcp" }, { "token" })
                try { client.workerPost("/api/workers/claim", JSONObject()); fail("Expected HTTP failure") }
                catch (error: PocketforgeClient.PocketforgeException) { assertEquals(status, error.httpStatus) }
                assertEquals(1, requests)
            } finally { server.stop(0) }
        }
    }
}
