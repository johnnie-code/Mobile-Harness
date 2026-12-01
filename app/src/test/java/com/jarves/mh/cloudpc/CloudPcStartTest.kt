package com.jarves.mh.cloudpc

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcStartTest {
    @get:Rule val compose=createComposeRule()
    @Test fun startWithoutKeyStillRequestsAndPreservesUnauthorizedReason() {
        MockWebServer().use { server ->
            server.start(); server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Access key missing"}"""))
            val client=CloudPcClient({server.url("/").toString()},{null})
            val failure=runCatching { client.control("start") }.exceptionOrNull()!!
            val request=server.takeRequest(2,TimeUnit.SECONDS)!!
            assertEquals("POST",request.method); assertEquals("/cloudpc/start",request.path)
            assertNull(request.getHeader("Authorization"))
            assertEquals("HTTP 401 · Access key missing",failure.message)
            assertEquals("Unauthorized",pcConnectionLabel(failure))
        }
    }
    @Test fun successfulStartRetainsHttpStatusAndMessage() {
        MockWebServer().use { server ->
            server.start(); server.enqueue(MockResponse().setResponseCode(202).setBody("""{"state":"starting","message":"Provisioning"}"""))
            val result=CloudPcClient({server.url("/").toString()},{"test-key"}).control("start")
            assertTrue(pcActionResult("start",result).contains("HTTP 202"))
            assertTrue(pcActionResult("start",result).contains("Provisioning"))
            assertEquals("Bearer test-key",server.takeRequest().getHeader("Authorization"))
        }
    }
    @Test fun inlineConnectionAndErrorAreVisibleWithMissingKeyInput() {
        val state=PcState(serverUrl="https://example.test",reachability="Unauthorized",needsKey=true,actionResult="start · HTTP 401 · Access key missing")
        compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { CloudPcConnectionInfo(state) {_,_->} } } }
        compose.onNodeWithTag("cloudpc-connection").assertTextContains("https://example.test · Unauthorized")
        compose.onNodeWithTag("cloudpc-action-result").assertTextEquals(state.actionResult)
        compose.onNodeWithText("Access key",useUnmergedTree=true).assertExists()
    }
    @Test fun networkErrorsAreUnreachableAndKeepTheirText() {
        assertEquals("https://example.test",effectiveCloudPcUrl("https://example.test/mcp"))
        val failure=java.net.ConnectException("Connection refused")
        assertEquals("Unreachable",pcConnectionLabel(failure))
        assertEquals("Connection refused",failure.message)
    }
}
