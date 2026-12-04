package com.jarves.mh.cloudpc

import com.jarves.mh.capabilities.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class HarnessBridgeTest {
    private fun shape(value: Any?): Any? = when(value) {
        is JSONObject -> value.keys().asSequence().sorted().associateWith { shape(value.get(it)) }
        is org.json.JSONArray -> (0 until value.length()).map { shape(value.get(it)) }
        else -> value
    }
    private fun frame(msg: JSONObject)=JSONObject().put("v",1).put("type","jrpc").put("msg",msg).toString()
    private fun call(method: String, params: JSONObject=JSONObject())=JSONObject().put("jsonrpc","2.0").put("id",7).put("method",method).put("params",params)
    @Test fun attachAndPongMatchContract()=runBlocking {
        val sent=mutableListOf<JSONObject>()
        val b=HarnessBridge(CapabilityRegistry(),this,{sent.add(it);true},{_,_->},{})
        b.attach()
        assertEquals(shape(JSONObject("""{"v":1,"type":"attach","role":"app","capabilities":["mh/session.start","tools/host"],"client":{"name":"mobile-harness","version":"1.0.22"}}""")),shape(sent.last()))
        b.receive("""{"v":1,"type":"ping","id":"p-17","ts":1796118000123}""")
        assertEquals(shape(JSONObject("""{"v":1,"type":"pong","id":"p-17"}""")),shape(sent.last()))
    }
    @Test fun completeRegistryInitializeAndToolProgress()=runBlocking {
        val r=CapabilityRegistry()
        repeat(100) { n -> r.register(Capability("tool.$n","test",CapabilityRegistry.schema(),execute={"result"})) }
        val sent=mutableListOf<JSONObject>(); val b=HarnessBridge(r,this,{sent.add(it);true},{_,_->},{})
        b.receive(frame(call("initialize"))); yield()
        assertEquals("2025-06-18",sent.last().getJSONObject("msg").getJSONObject("result").getString("protocolVersion"))
        b.receive(frame(call("tools/list"))); yield()
        assertEquals(100,sent.last().getJSONObject("msg").getJSONObject("result").getJSONArray("tools").length())
        sent.clear()
        b.receive(frame(call("tools/call",JSONObject("""{"name":"tool.99","arguments":{},"_meta":{"progressToken":"p"}}"""))))
        withTimeout(1000) { while(sent.none { it.optJSONObject("msg")?.has("id")==true }) yield() }
        assertFalse(sent.last().getJSONObject("msg").getJSONObject("result").getBoolean("isError"))
        assertEquals(2,sent.count {it.optJSONObject("msg")?.optString("method")=="notifications/progress"})
    }
    @Test fun unknownToolResourcesPromptsAndMethodErrors()=runBlocking {
        val sent=mutableListOf<JSONObject>(); val b=HarnessBridge(CapabilityRegistry(),this,{sent.add(it);true},{_,_->},{})
        b.receive(frame(call("tools/call",JSONObject().put("name","absent")))); yield()
        assertEquals(-32601,sent.last().getJSONObject("msg").getJSONObject("error").getInt("code"))
        for(method in listOf("resources/list","prompts/list","ping")) { b.receive(frame(call(method))); yield(); assertTrue(sent.last().getJSONObject("msg").has("result")) }
        b.receive(frame(call("sampling/createMessage"))); yield()
        assertEquals(-32601,sent.last().getJSONObject("msg").getJSONObject("error").getInt("code"))
    }
    @Test fun sessionRequestsEchoIdsAndDetachedFailsPending()=runBlocking {
        val sent=mutableListOf<JSONObject>(); var ready=false
        val b=HarnessBridge(CapabilityRegistry(),this,{sent.add(it);true},{_,r->ready=r},{})
        b.receive("""{"v":1,"type":"attached","role":"app","session":"abc","contract":1,"peer":{"role":"machine","present":true},"limits":{"frame_bytes":1048576,"inflight":32,"request_timeout_ms":60000,"ping_ms":15000}}""")
        assertTrue(ready)
        val task=async { b.request("mh/session.start",JSONObject("""{"agent_id":"opencode","prompt":"hello","model":"m","cwd":"/data/workspace","project_id":"p"}""")) }
        yield(); val msg=sent.last().getJSONObject("msg"); assertEquals("mh/session.start",msg.getString("method"))
        b.receive(frame(JSONObject().put("jsonrpc","2.0").put("id",msg.get("id")).put("result",JSONObject().put("session_id","s"))))
        assertEquals("s",task.await().getString("session_id"))
        b.receive("""{"v":1,"type":"bridge_detached","reason":"peer_detached","peer":"machine"}""")
        assertFalse(ready)
    }
    @Test fun oversizedUtf8AndUnknownFramesAreRejected()=runBlocking {
        var code=0; val sent=mutableListOf<JSONObject>()
        val b=HarnessBridge(CapabilityRegistry(),this,{sent.add(it);true},{_,_->},{},{c,_->code=c})
        b.receive("é".repeat(524289)); assertEquals(1009,code)
        b.receive("""{"v":2,"type":"other"}"""); assertFalse(sent.last().getBoolean("fatal"))
    }
    @Test fun concurrencyLimitReturnsBusyAndReleasesRequests()=runBlocking {
        val gate=CompletableDeferred<Unit>(); val r=CapabilityRegistry()
        r.register(Capability("slow","test",CapabilityRegistry.schema(),execute={gate.await(); "ok"}))
        val sent=mutableListOf<JSONObject>(); val b=HarnessBridge(r,this,{sent.add(it);true},{_,_->},{})
        repeat(33) { id -> b.receive(frame(call("tools/call",JSONObject().put("name","slow")).put("id",id))) }
        assertEquals(-32002,sent.single().getJSONObject("msg").getJSONObject("error").getInt("code"))
        assertEquals(32,sent.single().getJSONObject("msg").getInt("id"))
        gate.complete(Unit)
        withTimeout(1000) { while(sent.count { it.getJSONObject("msg").has("result") }<32) yield() }
    }
    @Test fun knownToolFailureIsResultRatherThanTransportError()=runBlocking {
        val r=CapabilityRegistry()
        r.register(Capability("fails","test",CapabilityRegistry.schema(),execute={error("tool failed")}))
        val sent=mutableListOf<JSONObject>(); val b=HarnessBridge(r,this,{sent.add(it);true},{_,_->},{})
        b.receive(frame(call("tools/call",JSONObject().put("name","fails"))))
        withTimeout(1000) { while(sent.none {it.getJSONObject("msg").has("result")}) yield() }
        val msg=sent.last().getJSONObject("msg")
        assertFalse(msg.has("error")); assertTrue(msg.getJSONObject("result").getBoolean("isError"))
    }
    @Test fun eventDedupIsPerSession() {
        val events=HarnessEvents()
        fun e(id: String,n: Int)=JSONObject().put("session_id",id).put("seq",n)
        assertTrue(events.accept(e("a",1))); assertFalse(events.accept(e("a",1))); assertTrue(events.accept(e("b",1))); assertTrue(events.accept(e("a",2)))
    }
    @Test fun accessNeverClaimsToolsFromServerFlagAlone() {
        val agent=HarnessAgent("opencode","OpenCode",true,"provider")
        assertEquals("None connected",harnessAccess(agent,true,false,true).tools)
        assertEquals("None connected",harnessAccess(agent,true,true,false).tools)
        assertEquals("None connected",harnessAccess(agent,false,true,true).tools)
        assertTrue(harnessAccess(agent,true,true,true).tools.startsWith("Full"))
        assertEquals("Unverified",harnessAccess(agent.copy(verified=false),true,true,true).inApp)
    }
}
