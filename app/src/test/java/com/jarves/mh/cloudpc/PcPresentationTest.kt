package com.jarves.mh.cloudpc

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class PcPresentationTest {
    @Test fun acceptedProvisioningResponseDoesNotCountAsDesktopReady() {
        listOf("starting","stopped","failed","unknown","").forEach {
            assertFalse(pcDesktopReady(JSONObject().put("state",it)))
        }
        assertTrue(pcDesktopReady(JSONObject().put("state","ready")))
        assertTrue(pcDesktopReady(JSONObject().put("state","running")))
    }
    @Test fun diagnosticsRedactStoredAndLabeledCredentialsAndStayBounded() {
        val message="request private-secret Authorization: Bearer other-secret token=third api_key=fourth"
        val result=redactPcDiagnostic(message,"private-secret")
        listOf("private-secret","other-secret","third","fourth").forEach {assertFalse(result.contains(it))}
        assertEquals(4000,redactPcDiagnostic("x".repeat(6000),null).length)
    }
}
