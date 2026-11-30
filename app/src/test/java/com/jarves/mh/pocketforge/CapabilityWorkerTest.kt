package com.jarves.mh.pocketforge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CapabilityWorkerTest {
    @Test fun genericPayloadAcceptsTypedArgumentsAndRejectsScopeMismatch() {
        validateWorkerPayload(JSONObject().put("operation","capability.list"))
        val invoke=JSONObject().put("operation","capability.invoke").put("name","nex.notes.list").put("arguments",JSONObject())
        validateWorkerPayload(invoke)
        assertTrue(runCatching { validateWorkerPayload(JSONObject(invoke.toString()).put("arguments","bad")) }.isFailure)
        assertTrue(runCatching { validateWorkerPayload(JSONObject(invoke.toString()).put("name",3)) }.isFailure)
        val scoped=JSONObject(invoke.toString()).put("projectId","one").put("arguments",JSONObject().put("projectId","two"))
        assertTrue(runCatching { validateWorkerPayload(scoped) }.isFailure)
        scoped.getJSONObject("arguments").put("projectId","one");validateWorkerPayload(scoped)
    }
}
