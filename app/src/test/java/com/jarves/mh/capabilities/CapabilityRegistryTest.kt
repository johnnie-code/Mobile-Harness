package com.jarves.mh.capabilities

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CapabilityRegistryTest {
    private fun registry(): CapabilityRegistry = CapabilityRegistry().apply {
        register(Capability("echo","Echo validated text",CapabilityRegistry.schema("text" to "string","count?" to "integer")) { JSONObject().put("echo",it.getString("text")) })
        register(Capability("failure","Fail safely",CapabilityRegistry.schema()) { error("Unavailable") })
    }
    @Test fun nexTransportDispatchPersistsAndReturnsStructuredValidationErrors() = runBlocking {
        val file=java.io.File.createTempFile("nex-registry", ".json");file.delete()
        try {
            val r=CapabilityRegistry();NexCapabilities.install(r,com.jarves.mh.nex.NexStore(file))
            val created=r.invoke("nex.inbox.save",JSONObject().put("data",JSONObject().put("title","Offline capture"))).getJSONObject("result")
            assertTrue(r.invoke("nex.inbox.convert",JSONObject().put("id",created.getString("id")).put("target","notes")).getBoolean("ok"))
            val reopened=CapabilityRegistry();NexCapabilities.install(reopened,com.jarves.mh.nex.NexStore(file))
            assertEquals(1,reopened.invoke("nex.notes.list",JSONObject()).getJSONArray("result").length())
            assertEquals(1,reopened.invoke("nex.search",JSONObject()).getJSONObject("result").getJSONArray("notes").length())
            assertEquals("INVALID_INPUT",r.invoke("nex.tasks.save",JSONObject().put("data",JSONObject().put("title","Bad task").put("projectId","missing"))).getJSONObject("error").getString("code"))
        } finally {file.delete()}
    }
    @Test fun legacyAliasesInvokeCanonicalToolsWithoutAdvertisingInvalidNames() = runBlocking {
        val r = registry()
        r.registerAlias("legacyEcho", "echo")
        assertTrue(r.contains("legacyEcho"))
        assertEquals("hi", r.invoke("legacyEcho", JSONObject().put("text", "hi")).getJSONObject("result").getString("echo"))
        assertFalse(r.tools().toString().contains("legacyEcho"))
        assertTrue(runCatching { r.registerAlias("bad alias", "echo") }.isFailure)
        assertTrue(runCatching { r.registerAlias("missing", "absent") }.isFailure)
        assertTrue(runCatching { r.registerAlias("echo", "echo") }.isFailure)
        assertTrue(runCatching { r.registerAlias("legacyEcho", "echo") }.isFailure)
    }
    @Test fun validatesAndDispatchesWithoutExecutingBadInput() = runBlocking {
        val r=registry()
        assertEquals("hello",r.invoke("echo",JSONObject().put("text","hello")).getJSONObject("result").getString("echo"))
        listOf(JSONObject(),JSONObject().put("text",1),JSONObject().put("text",""),JSONObject().put("text","hi").put("other",true),JSONObject().put("text","hi").put("count",1.5)).forEach {
            assertEquals("INVALID_INPUT",r.invoke("echo",it).getJSONObject("error").getString("code"))
        }
        assertEquals("NOT_FOUND",r.invoke("unknown",JSONObject()).getJSONObject("error").getString("code"))
        assertEquals("EXECUTION_FAILED",r.invoke("failure",JSONObject()).getJSONObject("error").getString("code"))
    }
    @Test fun mcpRejectsUnauthorizedBeforeParsingAndGeneratesToolsFromRegistry() = runBlocking {
        val r=registry();val endpoint=McpEndpoint(r) {"secret"}
        listOf(null,"secret","Bearer secre","Bearer secret ").forEach { assertEquals(401,endpoint.handle(it,"invalid json").first) }
        val request=JSONObject().put("jsonrpc","2.0").put("id",7).put("method","tools/list")
        val response=endpoint.handle("Bearer secret",request.toString())
        assertEquals(200,response.first);assertEquals(7,response.second.getInt("id"))
        assertEquals(r.tools().toString(),response.second.getJSONObject("result").getJSONArray("tools").toString())
        assertEquals(401,McpEndpoint(r) {null}.handle("Bearer secret",request.toString()).first)
    }
    @Test fun mcpCallAndErrorsUseTheSameDispatch() = runBlocking {
        val endpoint=McpEndpoint(registry()) {"secret"}
        val request=JSONObject().put("jsonrpc","2.0").put("id","abc").put("method","tools/call")
            .put("params",JSONObject().put("name","echo").put("arguments",JSONObject().put("text","hello")))
        val response=endpoint.handle("Bearer secret",request.toString()).second.getJSONObject("result")
        assertFalse(response.getBoolean("isError"))
        assertTrue(JSONObject(response.getJSONArray("content").getJSONObject(0).getString("text")).getBoolean("ok"))
        request.getJSONObject("params").put("arguments",JSONObject())
        assertTrue(endpoint.handle("Bearer secret",request.toString()).second.getJSONObject("result").getBoolean("isError"))
        assertTrue(endpoint.handle("Bearer secret","{").second.has("error"))
    }
}
