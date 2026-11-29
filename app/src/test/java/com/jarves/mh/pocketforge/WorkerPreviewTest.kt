package com.jarves.mh.pocketforge

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress

class WorkerPreviewTest {
    @Test fun localRedirectIsReturnedWithoutFollowingAndBodyIsBounded() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var redirected = false
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:${server.address.port}/forbidden")
            exchange.sendResponseHeaders(302, -1); exchange.close()
        }
        server.createContext("/forbidden") { exchange -> redirected = true; exchange.sendResponseHeaders(204, -1); exchange.close() }
        server.createContext("/large") { exchange ->
            val bytes = ByteArray(300000) { 'x'.code.toByte() }
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            runCatching { exchange.responseBody.use { it.write(bytes) } }
            exchange.close()
        }
        server.start()
        try {
            assertEquals(302, requestWorkerPreview(server.address.port, "redirect").getInt("status"))
            assertFalse(redirected)
            val large = requestWorkerPreview(server.address.port, "large")
            assertTrue(large.getBoolean("truncated"))
            assertEquals(262144, large.getString("body").length)
        } finally { server.stop(0) }
    }
}
