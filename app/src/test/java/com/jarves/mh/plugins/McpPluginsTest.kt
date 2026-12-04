package com.jarves.mh.plugins

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.StringReader
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class McpPluginsTest {
    private val context get()=RuntimeEnvironment.getApplication()
    @Before fun reset() {
        File(context.filesDir,"mcp-plugins.json").delete()
        context.getSharedPreferences("mcp-plugins",0).edit().clear().commit()
    }
    @Test fun importsUrlsAndNamedServersWithoutRunningCommands() {
        assertEquals("example.com",McpPluginConfig.parse("https://example.com/mcp").single().name)
        val config=McpPluginConfig.parse("""{"mcpServers":{"docs":{"url":"https://example.com/mcp","headers":{"Authorization":"Bearer private"}}}}""").single()
        assertEquals("docs",config.name);assertEquals("Bearer private",config.headers["Authorization"])
        listOf("http://example.com/mcp","https://user:secret@example.com/mcp","file:///tmp/server","https://example.com/#fragment",
            """{"command":"npx","args":["server"]}""",
            """{"url":"https://example.com","headers":{"Host":"evil"}}""",
            """{"url":"https://example.com","headers":{"X-Key":"bad\r\nInjected: yes"}}""").forEach {bad ->
            assertThrows(Exception::class.java) {McpPluginConfig.parse(bad)}
        }
    }
    @Test fun grantsArePerAgentPerToolAndRevocable() {
        val store=McpPluginStore(context)
        val plugin=store.add(McpPluginConfig.parse("https://example.com/mcp").single(),JSONArray("""[{"name":"read","inputSchema":{"type":"object"}}]"""))
        assertFalse(store.anyEnabled());assertFalse(store.allowed("claude",plugin,"read"))
        store.enable("claude-code",plugin,true)
        assertTrue(store.anyEnabled("claude"));assertFalse(store.allowed("claude",plugin,"read"))
        store.allow("claude",plugin,"read",true)
        assertTrue(store.allowed("claude-code",plugin,"read"));assertFalse(store.allowed("codex",plugin,"read"));assertFalse(store.allowed("claude",plugin,"write"))
        store.enable("claude",plugin,false);assertFalse(store.allowed("claude",plugin,"read"))
        store.allow("claude",plugin,"enabled",true);assertFalse(store.anyEnabled())
        store.remove(plugin.id);assertTrue(store.list().isEmpty());assertFalse(store.anyEnabled())
    }
    @Test fun pluginDispatchRequiresIdentityAndHonorsLiveRevocation() = runBlocking {
        val store=McpPluginStore(context)
        val plugin=store.add(McpPluginConfig.parse("https://example.com/mcp").single(),JSONArray("""[{"name":"read","inputSchema":{"type":"object"}}]"""))
        val registry=com.jarves.mh.capabilities.CapabilityRegistry()
        PluginCapabilities.install(registry,context)
        assertFalse(registry.invoke("plugins.list",JSONObject()).getBoolean("ok"))
        kotlinx.coroutines.withContext(CapabilityCaller("claude")) {
            assertEquals(0,registry.invoke("plugins.list",JSONObject()).getJSONArray("result").length())
            store.enable("claude",plugin,true);store.allow("claude",plugin,"read",true)
            val args=JSONObject().put("pluginId",plugin.id)
            assertEquals(1,registry.invoke("plugins.tools",args).getJSONArray("result").length())
            store.allow("claude",plugin,"read",false)
            assertEquals(0,registry.invoke("plugins.tools",args).getJSONArray("result").length())
            // Denied before an HTTP request is made to the example endpoint.
            assertFalse(registry.invoke("plugins.call",JSONObject().put("pluginId",plugin.id).put("tool","read").put("arguments",JSONObject())).getBoolean("ok"))
            store.enable("claude",plugin,false)
            assertFalse(registry.invoke("plugins.tools",args).getBoolean("ok"))
        }
    }
    @Test fun sseSkipsNotificationsAndBoundsLinesBeforeAllocatingUnboundedText() {
        val stream="data: {\"method\":\"notice\"}\n\ndata: {\"id\":2,\"result\":{}}\n\n"
        assertEquals(2,HttpMcpClient.readSse(StringReader(stream).buffered(),2).getInt("id"))
        assertThrows(IllegalArgumentException::class.java) {HttpMcpClient.readSse(StringReader("x".repeat(2097153)).buffered(),1)}
    }
    @Test fun transportDoesNotForwardCredentialsAcrossRedirects() = runBlocking {
        MockWebServer().use { source -> MockWebServer().use { target ->
            source.start();target.start()
            source.enqueue(MockResponse().setResponseCode(302).setHeader("Location",target.url("/steal")))
            val failure=runCatching {HttpMcpClient(source.url("/mcp").toString(),mapOf("Authorization" to "private")).tools()}.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals(0,target.requestCount)
        }}
    }
    @Test fun transportInitializesSessionAndCallsWithPrivateHeaders() = runBlocking {
        MockWebServer().use { server ->
            fun enqueue(id:Int,result:JSONObject) {server.enqueue(MockResponse().setHeader("Content-Type","application/json").setHeader("Mcp-Session-Id","session-1").setBody(JSONObject().put("jsonrpc","2.0").put("id",id).put("result",result).toString()))}
            enqueue(1,JSONObject().put("protocolVersion","2024-11-05"))
            server.enqueue(MockResponse().setResponseCode(202))
            enqueue(2,JSONObject().put("tools",JSONArray("""[{"name":"echo","inputSchema":{"type":"object"}}]""")))
            enqueue(1,JSONObject().put("protocolVersion","2024-11-05"))
            server.enqueue(MockResponse().setResponseCode(202))
            enqueue(3,JSONObject().put("content",JSONArray("""[{"type":"text","text":"hello"}]""")))
            server.start()
            val client=HttpMcpClient(server.url("/mcp").toString(),mapOf("Authorization" to "Bearer private"))
            assertEquals("echo",client.tools().getJSONObject(0).getString("name"))
            assertEquals("hello",client.call("echo",JSONObject().put("text","hello")).getJSONArray("content").getJSONObject(0).getString("text"))
            val methods=listOf("initialize","notifications/initialized","tools/list","initialize","notifications/initialized","tools/call")
            methods.forEach { method ->
                val request=server.takeRequest();val body=JSONObject(request.body.readUtf8())
                assertEquals(method,body.getString("method"));assertEquals("Bearer private",request.getHeader("Authorization"))
                assertEquals(if(method=="initialize") null else "session-1",request.getHeader("Mcp-Session-Id"))
                if(method=="tools/call") assertEquals("hello",body.getJSONObject("params").getJSONObject("arguments").getString("text"))
            }
        }
    }
}
