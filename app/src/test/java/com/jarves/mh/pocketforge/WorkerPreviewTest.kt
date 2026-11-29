package com.jarves.mh.pocketforge

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class WorkerPreviewTest {
    @Test fun localRedirectIsReturnedWithoutFollowingAndBodyIsBounded() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/forbidden")))
            assertEquals(302, requestWorkerPreview(server.port, "redirect").getInt("status"))
            assertEquals(1, server.requestCount)
            server.enqueue(MockResponse().setBody("x".repeat(300000)))
            val large = requestWorkerPreview(server.port, "large")
            assertTrue(large.getBoolean("truncated"))
            assertEquals(262144, large.getString("body").length)
        }
    }
}
