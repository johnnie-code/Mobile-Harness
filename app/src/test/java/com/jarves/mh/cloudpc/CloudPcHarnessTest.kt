package com.jarves.mh.cloudpc

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import com.jarves.mh.capabilities.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Exercises the real Claude MCP config and the installed mh executable for shell harnesses.
 * No vendor model/process is downloaded or impersonated by these tests. */
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcHarnessTest {
    private lateinit var cloud: MockWebServer
    private lateinit var loopback: MockWebServer
    private lateinit var root: File
    private var fileData=""
    private val polls=mutableMapOf<String,Int>()
    private val commands=mutableMapOf<String,String>()
    private var features=true
    private val app get()=RuntimeEnvironment.getApplication()
    @Before fun setup() {
        root=kotlin.io.path.createTempDirectory("harness").toFile()
        cloud=MockWebServer()
        cloud.dispatcher=object: okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val p=r.path!!
                if(p=="/cloudpc/status") return json(JSONObject().put("state","ready").put("features",JSONObject().put("files",features).put("agent_exec",features).put("desktop",features).put("monitor",features)))
                if(p=="/cloudpc/agent/exec") {
                    val cmd=JSONObject(r.body.readUtf8()).getString("cmd"); val id="j${commands.size}";commands[id]=cmd
                    if(cmd.startsWith("python3")) {
                        val payload=Regex("b64decode\\('([^']+)'\\)").find(cmd.replace("'\\''","'"))!!.groupValues[1]
                        val q=JSONObject(String(Base64.decode(payload,Base64.DEFAULT)))
                        if(q.getString("op")=="write") fileData=q.getJSONObject("args").getString("data")
                    }
                    return json(JSONObject().put("job_id",id).put("state","queued"))
                }
                if(p.startsWith("/cloudpc/agent/jobs/")) {
                    val id=p.substringAfter("/jobs/").substringBefore('?'); val n=polls.getOrDefault(id,0);polls[id]=n+1
                    assertEquals(if(n==0) "" else "1",p.substringAfter("since="))
                    val cmd=commands.getValue(id)
                    val text=if(cmd.startsWith("python3")) {
                        if(n==0) "{\"data\":" else "\"$fileData\"}"
                    } else if(n==0) "first" else "second"
                    return json(JSONObject().put("job_id",id).put("cursor",n+1).put("state",if(n==0) "running" else "completed").put("exit_code",if(n==0) JSONObject.NULL else 0).put("chunks",org.json.JSONArray().put(JSONObject().put("seq",n+1).put("stream","stdout").put("data",text))))
                }
                if(p.startsWith("/cloudpc/desktop?session=tool-")) return MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
                    override fun onClosing(ws: WebSocket,code: Int,reason: String) {ws.close(code,reason)}
                    override fun onOpen(ws: WebSocket,response: Response) {
                        val image=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.RED)}
                        val png=java.io.ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                        ws.send("""{"type":"connected","width":1,"height":1,"session":"test","encodings":["png"]}""")
                        ws.send("""{"type":"frame","rects":[{"x":0,"y":0,"width":1,"height":1,"encoding":"png","data":"${Base64.encodeToString(png.toByteArray(),Base64.NO_WRAP)}"}]}""")
                    }
                })
                return MockResponse().setResponseCode(404)
            }
        };cloud.start()
        val registry=CapabilityRegistry();CloudPcToolProvider(CloudPcClient({cloud.url("/").toString()},{"cloud-token"})).install(registry)
        loopback=MockWebServer();loopback.dispatcher=object: okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                val token=AgentToolAccess.authorizedToken(app,r.getHeader("Authorization"),"master") ?: return MockResponse().setResponseCode(401)
                val reply=runBlocking { McpEndpoint(registry) {token}.handle(r.getHeader("Authorization"),r.body.readUtf8()) }
                return json(reply.second).setResponseCode(reply.first)
            }
        };loopback.start(8765)
        app.getSharedPreferences("capability-tools",0).edit().clear().putBoolean("enabled",true).apply()
    }
    @After fun cleanup() {loopback.shutdown();cloud.shutdown();root.deleteRecursively()}
    private fun json(v: JSONObject)=MockResponse().setHeader("Content-Type","application/json").setBody(v.toString())
    private fun runHarness(agent: String) {
        app.getSharedPreferences("capability-tools",0).edit().putBoolean(agent,true).apply()
        val config=AgentToolAccess.prepare(app,agent,root)
        if(agent=="claude") {
            assertEquals("http://127.0.0.1:8765/mcp",JSONObject(config!!.readText()).getJSONObject("mcpServers").getJSONObject("mobile-harness").getString("url"))
            assertFalse(config.readText().contains("master"))
            assertTrue(AgentToolAccess.claudeArgs(config).contains("--mcp-config"))
        } else { assertTrue(File(root,"usr/local/bin/mh").canExecute()); assertTrue(AgentToolAccess.prompt(app,agent).contains("cloudpc_exec")) }
        val token=AgentToolAccess.scopedToken("master",agent)
        fun request(name: String, args: JSONObject=JSONObject()): JSONObject {
            if(agent!="claude") {
                val p=ProcessBuilder("node",File(root,"usr/local/bin/mh").absolutePath,"call",name,args.toString()).apply {environment()["MH_TOOLS_TOKEN"]=token}.start()
                val ended=p.waitFor(15,TimeUnit.SECONDS)
                if(!ended) p.destroyForcibly()
                assertTrue("mh bridge timed out",ended)
                val text=p.inputStream.bufferedReader().readText();val errors=p.errorStream.bufferedReader().readText()
                assertEquals(text+errors,0,p.exitValue());return JSONObject(text).getJSONObject("result")
            }
            val body=JSONObject().put("jsonrpc","2.0").put("id",1).put("method","tools/call").put("params",JSONObject().put("name",name).put("arguments",args))
            val connection=java.net.URL("http://127.0.0.1:8765/mcp").openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod="POST";connection.connectTimeout=5000;connection.readTimeout=15000;connection.doOutput=true;connection.setRequestProperty("Authorization","Bearer $token")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                val rpc=JSONObject(connection.inputStream.bufferedReader().readText()).getJSONObject("result")
                assertFalse(rpc.toString(),rpc.getBoolean("isError"))
                if(name=="cloudpc_screenshot") assertEquals("image",rpc.getJSONArray("content").getJSONObject(1).getString("type"))
                return JSONObject(rpc.getJSONArray("content").getJSONObject(0).getString("text")).getJSONObject("result").apply {
                    if(name=="cloudpc_screenshot") put("data",rpc.getJSONArray("content").getJSONObject(1).getString("data"))
                }
            } finally {connection.disconnect()}
        }
        assertEquals("ready",request("cloudpc_status").getString("state"))
        val id=request("cloudpc_exec",JSONObject().put("cmd","build")).getString("job_id")
        val first=request("cloudpc_exec",JSONObject().put("job_id",id))
        val second=request("cloudpc_exec",JSONObject().put("job_id",id).put("since",first.get("cursor").toString()))
        assertEquals("firstsecond",first.getJSONArray("chunks").getJSONObject(0).getString("data")+second.getJSONArray("chunks").getJSONObject(0).getString("data"))
        request("cloudpc_write_file",JSONObject().put("path","/data/workspace/a.txt").put("data","aGVsbG8="))
        assertEquals("aGVsbG8=",request("cloudpc_read_file",JSONObject().put("path","/data/workspace/a.txt")).getString("data"))
        request("cloudpc_write_file",JSONObject().put("path","/data/workspace/empty.txt").put("data",""))
        assertEquals("",request("cloudpc_read_file",JSONObject().put("path","/data/workspace/empty.txt")).getString("data"))
        val shot=request("cloudpc_screenshot");val bytes=Base64.decode(shot.getString("data"),Base64.DEFAULT)
        assertEquals(Color.RED,BitmapFactory.decodeByteArray(bytes,0,bytes.size).getPixel(0,0))
        app.getSharedPreferences("capability-tools",0).edit().putBoolean(agent,false).apply()
        assertNull(AgentToolAccess.authorizedToken(app,"Bearer $token","master"))
        assertNotEquals(token,"master")
        assertTrue(commands.values.any {it=="build"})
    }
    @Test fun claudeNativeMcpReachesSharedMachine()=runHarness("claude")
    @Test fun antigravityInstalledShellBridgeReachesSharedMachine()=runHarness("antigravity")
    @Test fun deepseekInstalledShellBridgeReachesSharedMachine()=runHarness("deepseek")
    @Test fun disabledFeaturesHiddenAndRejectedWithReason()=runBlocking {
        features=false
        val registry=CapabilityRegistry();CloudPcToolProvider(CloudPcClient({cloud.url("/").toString()},{"cloud-token"})).install(registry)
        registry.refreshTools()
        assertFalse(registry.tools().toString().contains("cloudpc_exec"))
        val result=registry.invoke("cloudpc_exec",JSONObject().put("cmd","build"))
        assertFalse(result.getBoolean("ok")); assertTrue(result.toString().contains("unavailable"));assertTrue(commands.isEmpty())
    }
}
