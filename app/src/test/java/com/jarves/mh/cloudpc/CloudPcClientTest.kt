package com.jarves.mh.cloudpc

import android.graphics.Bitmap
import android.util.Base64
import okhttp3.*
import okhttp3.mockwebserver.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: CloudPcClient
    @Before fun setup() { server=MockWebServer(); server.start(); client=CloudPcClient({server.url("/").toString()},{"test-session-token"}) }
    @After fun cleanup() { server.shutdown() }
    @Test fun failedStatusAndAsyncExecUseSessionAuth() {
        server.enqueue(MockResponse().setBody("""{"state":"failed:PROVISION_FAILED","last_error":"No capacity"}"""))
        val state=client.status(); assertEquals("failed:PROVISION_FAILED",state.getString("state"))
        val request=server.takeRequest(); assertEquals("/cloudpc/status",request.path); assertEquals("Bearer test-session-token",request.getHeader("Authorization"))
        server.enqueue(MockResponse().setBody("""{"job_id":"job-1"}"""))
        assertEquals("job-1",client.exec(JSONObject().put("cmd","make").put("timeout_ms",30000)).getString("job_id"))
        assertEquals("/cloudpc/agent/exec",server.takeRequest().path)
        server.enqueue(MockResponse().setBody("""{"job_id":"job-1","state":"completed","chunks":[{"seq":1,"stream":"stdout","data":"built"}],"cursor":1,"truncated":false,"exit_code":0}"""))
        assertEquals("built",client.job("job-1").getJSONArray("chunks").getJSONObject(0).getString("data")); assertEquals("/cloudpc/agent/jobs/job-1?since=",server.takeRequest().path)
    }
    @Test fun decodesRealPngAndRawFramebufferAndPointerTap() {
        val frames=LinkedBlockingQueue<JSONObject>(); val input=LinkedBlockingQueue<JSONObject>()
        val tile=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        val png=java.io.ByteArrayOutputStream().also { tile.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray()
        server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
            override fun onClosing(ws: WebSocket,code: Int,reason: String) { ws.close(code,reason) }
            override fun onOpen(ws: WebSocket,response: Response) {
                ws.send("""{"type":"connected","session":"desktop-one","width":2,"height":1,"encodings":["png","raw"]}""")
                ws.send(JSONObject().put("type","frame").put("rects",JSONArray().put(JSONObject().put("x",0).put("y",0).put("width",1).put("height",1).put("encoding","png").put("data",Base64.encodeToString(png,Base64.NO_WRAP)))).toString())
            }
            override fun onMessage(ws: WebSocket,text: String) { input.offer(JSONObject(text)) }
        }))
        val socket=client.socket("desktop","desktop-one",{frames.offer(it)},{})
        val framebuffer=PcFramebuffer(); framebuffer.apply(requireNotNull(frames.poll(5,TimeUnit.SECONDS)))
        assertEquals(android.graphics.Color.RED,framebuffer.apply(requireNotNull(frames.poll(5,TimeUnit.SECONDS)))!!.getPixel(0,0))
        val raw=JSONObject("""{"type":"frame","rects":[{"x":1,"y":0,"width":1,"height":1,"encoding":"raw","data":"AP8A/w=="}]}""")
        assertEquals(android.graphics.Color.GREEN,framebuffer.apply(raw)!!.getPixel(1,0))
        val view=DesktopView(org.robolectric.RuntimeEnvironment.getApplication()) { socket.send(it); Unit }
        view.frame=framebuffer.bitmap; view.layout(0,0,200,100)
        view.draw(android.graphics.Canvas(Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888)))
        val time=android.os.SystemClock.uptimeMillis()
        val down=android.view.MotionEvent.obtain(time,time,android.view.MotionEvent.ACTION_DOWN,150f,50f,0)
        val up=android.view.MotionEvent.obtain(time,time+10,android.view.MotionEvent.ACTION_UP,150f,50f,0)
        view.onTouchEvent(down); view.onTouchEvent(up); down.recycle(); up.recycle()
        assertEquals(1,requireNotNull(input.poll(5,TimeUnit.SECONDS)).getInt("buttons")); assertEquals(0,requireNotNull(input.poll(5,TimeUnit.SECONDS)).getInt("buttons"))
        val ime=view.onCreateInputConnection(android.view.inputmethod.EditorInfo())
        ime.setComposingText("é",1); ime.finishComposingText()
        val keyDown=requireNotNull(input.poll(5,TimeUnit.SECONDS)); val keyUp=requireNotNull(input.poll(5,TimeUnit.SECONDS))
        assertEquals("key",keyDown.getString("type")); assertEquals(233,keyDown.getInt("key")); assertTrue(keyDown.getBoolean("down")); assertFalse(keyUp.getBoolean("down"))
        socket.close()
    }
    @Test fun terminalDetachReattachAndDesktopReconnectKeepSessionId() {
        val input=LinkedBlockingQueue<JSONObject>()
        repeat(4) { server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
            override fun onClosing(ws: WebSocket,code: Int,reason: String) { ws.close(code,reason) }
            override fun onOpen(ws: WebSocket,response: Response) { ws.send("""{"type":"state","state":"ready"}""") }
            override fun onMessage(ws: WebSocket,text: String) { input.offer(JSONObject(text)) }
        })) }
        for(kind in listOf("terminal","desktop")) {
            repeat(2) {
                val frames=LinkedBlockingQueue<JSONObject>()
                val socket=client.socket(kind,"persistent-session",{frames.offer(it)},{})
                assertNotNull(frames.poll(5,TimeUnit.SECONDS)); assertEquals("/cloudpc/$kind?session=persistent-session",server.takeRequest().path)
                socket.send(JSONObject().put("type","detach")); assertEquals("detach",requireNotNull(input.poll(5,TimeUnit.SECONDS)).getString("type")); socket.close()
            }
        }
    }
    @Test fun automaticReconnectUsesTheOriginalSessionId() = kotlinx.coroutines.runBlocking {
        server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
            override fun onClosing(ws: WebSocket,code: Int,reason: String) { ws.close(code,reason) }
            override fun onOpen(ws: WebSocket,response: Response) { ws.close(1012,"machine gateway restarted") }
        }))
        server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
            override fun onClosing(ws: WebSocket,code: Int,reason: String) { ws.close(code,reason) }
            override fun onOpen(ws: WebSocket,response: Response) { ws.send("""{"type":"connected","width":1,"height":1}""") }
        }))
        val resumed=kotlinx.coroutines.CompletableDeferred<Unit>()
        val task=kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            maintainPcSession(client,"desktop","resume-id",{if(it.optString("type")=="connected") resumed.complete(Unit)},{},{},10)
        }
        try {
            kotlinx.coroutines.withTimeout(10000) { resumed.await() }
            assertEquals("/cloudpc/desktop?session=resume-id",server.takeRequest().path)
            assertEquals("/cloudpc/desktop?session=resume-id",server.takeRequest().path)
        } finally { task.cancel(); task.join() }
    }
    @Test fun eventsResumeAtCursorAndKeepSessionAuth() {
        server.enqueue(MockResponse().setHeader("Content-Type","text/event-stream").setBody("id: transition-4\ndata: {\"state\":\"degraded\",\"last_error\":\"desktop offline\"}\n\n"))
        var active=true
        client.events("transition-3",{active}) { id,event -> assertEquals("transition-4",id); assertEquals("degraded",event.getString("state")); active=false }
        val request=server.takeRequest(); assertEquals("/cloudpc/events?since=transition-3",request.path); assertEquals("Bearer test-session-token",request.getHeader("Authorization"))
    }
    @Test fun rejectsInvalidFramebufferBounds() {
        val f=PcFramebuffer(); f.apply(JSONObject("""{"type":"connected","width":1,"height":1}"""))
        assertThrows(IllegalArgumentException::class.java) { f.apply(JSONObject("""{"type":"frame","rects":[{"x":1,"y":0,"width":1,"height":1,"data":"AAAAAA=="}]}""")) }
    }
    @Test fun secretsAndRemoteErrorsAreNotReflected() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("test-session-token private-key"))
        val error=assertThrows(Exception::class.java) {client.status()}; assertFalse(error.message.orEmpty().contains("test-session-token"))
    }
}
