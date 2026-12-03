package com.jarves.mh.runtime

import com.jarves.mh.model.RuntimeEvent
import okhttp3.Credentials
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MimoApiTest {
    @Test fun detectsOnlyConnectedModelsAndPreservesSlashInModelId() {
        val models = MimoModel.connected(JSONObject("""{"connected":["custom"],"all":[
          {"id":"custom","models":{"vendor/model":{"name":"My model"}}},
          {"id":"offline","models":{"other":{"name":"Other"}}}]}"""))
        assertEquals(listOf(MimoModel("custom", "vendor/model", "My model")), models)
        assertEquals("custom/vendor/model", models.single().key)
    }
    @Test fun authenticatesSessionPromptAndExplicitPermissionReplies() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"id":"ses_1"}"""))
            server.enqueue(MockResponse().setResponseCode(204))
            server.enqueue(MockResponse().setBody("true"))
            server.enqueue(MockResponse().setBody("true"))
            server.start()
            val api = MimoApi(server.url("/").newBuilder().host("127.0.0.1").build().toString(), "private")
            assertEquals("ses_1", api.createSession())
            api.prompt("ses_1", "Work here", MimoModel("custom", "vendor/model", "Model"))
            server.enqueue(MockResponse().setResponseCode(204))
            api.permission("per_1", true); api.permission("per_2", false)
            api.abort("ses_1")
            val requests = (1..5).map { server.takeRequest() }
            requests.forEach { assertEquals(Credentials.basic("mimocode", "private"), it.getHeader("Authorization")) }
            assertEquals("/session", requests[0].path)
            assertEquals("/session/ses_1/prompt_async", requests[1].path)
            val body = JSONObject(requests[1].body.readUtf8())
            assertEquals("vendor/model", body.getJSONObject("model").getString("modelID"))
            assertEquals("Work here", body.getJSONArray("parts").getJSONObject(0).getString("text"))
            assertEquals("once", JSONObject(requests[2].body.readUtf8()).getString("reply"))
            assertEquals("reject", JSONObject(requests[3].body.readUtf8()).getString("reply"))
            assertEquals("/session/ses_1/abort", requests[4].path)
        }
    }
    @Test fun refusesRemoteEndpointsRedirectsAndUnexpectedResponseShapes() {
        listOf("https://example.com/", "http://localhost/", "http://127.0.0.1/path", "http://127.0.0.1/?secret=x").forEach {
            assertThrows(IllegalArgumentException::class.java) { MimoApi(it, "password") }
        }
        MockWebServer().use { from -> MockWebServer().use { to ->
            from.start(); to.start()
            from.enqueue(MockResponse().setResponseCode(302).setHeader("Location", to.url("/steal")))
            assertThrows(IllegalStateException::class.java) { MimoApi(from.url("/").newBuilder().host("127.0.0.1").build().toString(), "secret").health() }
            assertEquals(0, to.requestCount)
        } }
    }
    @Test fun readsSseAndStopsWhenConsumerCompletes() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                ": heartbeat\r\n\r\ndata: {\"type\":\"server.connected\"}\r\n\r\ndata: {\"type\":\"session.status\",\n" +
                "data: \"properties\":{\"sessionID\":\"ses_1\"}}\n\n"))
            server.start()
            val events = mutableListOf<JSONObject>()
            MimoApi(server.url("/").newBuilder().host("127.0.0.1").build().toString(), "secret").events { events.add(it); events.size < 2 }
            assertEquals(listOf("server.connected", "session.status"), events.map { it.getString("type") })
        }
    }
    @Test fun disconnectedEventStreamNeverCountsAsSuccess() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(": heartbeat\n\n"))
            server.start()
            assertThrows(IllegalStateException::class.java) { MimoApi(server.url("/").newBuilder().host("127.0.0.1").build().toString(), "secret").events { true } }
        }
    }
    @Test fun filtersForeignSessionsUserEchoAndMapsActualTextDeltasAndApprovals() {
        val d = MimoEventDecoder("ses_1", "local")
        fun event(type: String, props: String) = d.decode(JSONObject().put("type", type).put("properties", JSONObject(props)))
        event("message.updated", """{"info":{"sessionID":"ses_1","id":"u1","role":"user"}}""")
        assertTrue(event("message.part.updated", """{"part":{"sessionID":"ses_1","messageID":"u1","id":"p0","type":"text","text":"User prompt"}}""").isEmpty())
        event("message.updated", """{"info":{"sessionID":"ses_1","id":"a1","role":"assistant"}}""")
        val first = event("message.part.updated", """{"part":{"sessionID":"ses_1","messageID":"a1","id":"p1","type":"text","text":"Hello"}}""").single() as RuntimeEvent.AssistantSnapshot
        assertEquals("Hello", first.text); assertEquals("local", first.sessionId)
        val next = event("message.part.delta", """{"sessionID":"ses_1","messageID":"a1","partID":"p1","field":"text","delta":" world"}""").single() as RuntimeEvent.AssistantSnapshot
        assertEquals("Hello world", next.text); assertEquals(first.messageId, next.messageId)
        assertTrue(event("message.part.updated", """{"part":{"sessionID":"ses_1","messageID":"a1","id":"p1","type":"text","text":"Hello world"}}""").isEmpty())
        assertTrue(event("permission.asked", """{"sessionID":"someone_else","id":"bad"}""").isEmpty())
        val permission = event("permission.asked", """{"sessionID":"ses_1","id":"per_1","permission":"bash","patterns":["git status"]}""").single() as RuntimeEvent.ToolRequested
        assertEquals("per_1", permission.request.approvalId)
        assertEquals("local", permission.request.sessionId)
        event("session.status", """{"sessionID":"ses_1","status":{"type":"idle"}}"""); assertFalse(d.idle)
        event("session.status", """{"sessionID":"ses_1","status":{"type":"busy"}}""")
        event("session.status", """{"sessionID":"foreign","status":{"type":"idle"}}"""); assertFalse(d.idle)
        event("session.status", """{"sessionID":"ses_1","status":{"type":"idle"}}"""); assertTrue(d.idle)
        event("session.error", """{"sessionID":"ses_1","error":{"name":"APIError","data":{"message":"No API key"}}}""")
        assertEquals("No API key", d.failure)
    }
    @Test fun verifiesResumeSessionAndSurfacesMissingSessionWithoutCreatingAnother() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"id":"ses_existing"}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            server.start()
            val api=MimoApi(server.url("/").newBuilder().host("127.0.0.1").build().toString(),"secret")
            assertEquals("ses_existing",api.session("ses_existing").getString("id"))
            assertThrows(IllegalStateException::class.java) {api.session("ses_missing")}
            assertEquals("/session/ses_existing",server.takeRequest().path)
            assertEquals("/session/ses_missing",server.takeRequest().path)
            assertEquals(2,server.requestCount)
        }
    }
    @Test fun cancellationInterruptsAnActiveHttpStream() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.NO_RESPONSE))
            server.start()
            val api=MimoApi(server.url("/").newBuilder().host("127.0.0.1").build().toString(),"secret")
            val worker=java.util.concurrent.Executors.newSingleThreadExecutor()
            try {
                val future=worker.submit<Throwable?> {runCatching {api.events {true}}.exceptionOrNull()}
                assertNotNull(server.takeRequest(5,java.util.concurrent.TimeUnit.SECONDS))
                api.cancel()
                assertNotNull(future.get(5,java.util.concurrent.TimeUnit.SECONDS))
            } finally {api.cancel();worker.shutdownNow()}
        }
    }

}
