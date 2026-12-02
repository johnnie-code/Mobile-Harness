package com.jarves.mh.cloudpc

import kotlinx.coroutines.*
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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudCliAgentTest {
    private lateinit var server: MockWebServer
    private lateinit var api: CloudPcClient
    private lateinit var workspace: File
    private val jobs=mutableMapOf<String,JSONObject>()
    private val opened=mutableListOf<Long>()
    private var machineState="ready"
    @Before fun setup() {
        workspace=kotlin.io.path.createTempDirectory("cloud-cli").toFile()
        server=MockWebServer();server.dispatcher=object: okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                assertEquals("Bearer session-token",r.getHeader("Authorization"))
                if(r.path=="/cloudpc/status") return response(JSONObject().put("state",machineState).put("last_error","Capacity unavailable").put("features",JSONObject().put("agent_exec",true)))
                if(r.path=="/cloudpc/agent/exec") {
                    val body=JSONObject(r.body.readUtf8());val id="j${jobs.size}"
                    val process=ProcessBuilder("sh","-c",body.getString("cmd")).apply {environment()["DISPLAY"]=":77"}.start()
                    val out=process.inputStream.bufferedReader().readText();val err=process.errorStream.bufferedReader().readText()
                    assertTrue(process.waitFor(10,TimeUnit.SECONDS))
                    jobs[id]=JSONObject().put("job_id",id).put("state",if(process.exitValue()==0) "completed" else "failed").put("exit_code",process.exitValue()).put("cursor",1).put("chunks",org.json.JSONArray().put(JSONObject().put("stream","stdout").put("data",out)).put(JSONObject().put("stream","stderr").put("data",err)))
                    return response(JSONObject().put("job_id",id))
                }
                if(r.path!!.startsWith("/cloudpc/agent/jobs/")) return response(jobs.getValue(r.path!!.substringAfter("/jobs/").substringBefore('?')))
                return MockResponse().setResponseCode(404)
            }
        };server.start();api=CloudPcClient({server.url("/").toString()},{"session-token"})
    }
    @After fun cleanup() {opened.forEach {ProcessBuilder("kill",it.toString()).start().waitFor()};server.shutdown();workspace.deleteRecursively()}
    private fun response(v: JSONObject)=MockResponse().setBody(v.toString())
    private fun fixture(): CloudCliEntry {
        val data=JSONObject(CloudCliCatalog.load(RuntimeEnvironment.getApplication()).first {it.id=="freebuff"}.data.toString())
        // Fake vendor binaries exercise the actual Linux provisioning/desktop launcher, never npm.
        val root=File(workspace,".mobile-harness/agents/fixture")
        val bin=File(root,"bin");bin.mkdirs()
        File(bin,"tmux").apply {writeText("#!/bin/sh\nprintf '%s\\n' \"\$*\" >> '${root.absolutePath}/tmux.log'\n[ \"\$1\" != has-session ]\n");setExecutable(true)}
        File(bin,"xterm").apply {writeText("#!/bin/sh\nprintf '%s\\n' \"\$*\" > '${root.absolutePath}/xterm.log'\nexec sleep 30\n");setExecutable(true)}
        return CloudCliEntry(data.put("id","fixture").put("binary","bin/fixture").put("install","printf '#!/bin/sh\\necho actual-agent-output\\n' > \"\$AGENT_ROOT/bin/fixture\"\nchmod +x \"\$AGENT_ROOT/bin/fixture\""))
    }
    @Test fun realJournalInstallProbeAndDesktopLaunchWithMockVendorProcess()=runBlocking {
        val agent=CloudCliAgent(api,fixture(),workspace.absolutePath)
        assertFalse(agent.inspect().getBoolean("installed"))
        assertTrue(runCatching {agent.launch(false)}.exceptionOrNull()!!.message!!.contains("not installed"))
        assertTrue(agent.install().getBoolean("installed"))
        val root=File(workspace,".mobile-harness/agents/fixture")
        assertTrue(File(root,"journal.json").readText().contains("fixture"))
        val launch=agent.launch(false);opened.add(launch.getLong("pid"))
        assertEquals("desktop-terminal",launch.getString("surface"))
        assertTrue(File(root,"tmux.log").readText().contains("new-session -d -s mh-cli-fixture"))
        assertTrue(File(root,"xterm.log").readText().contains("attach-session -t mh-cli-fixture"))
        assertTrue(File(root,"tmux.log").readText().contains(File(root,"home").absolutePath))
        File(root,"bin/fixture").delete()
        val replay=agent.launch(false);opened.add(replay.getLong("pid"))
        assertTrue(File(root,"bin/fixture").exists()) // persistent journal restores missing binary
    }
    private fun sync(agent: CloudCliAgent): Pair<Int,String> {
        val process=ProcessBuilder("sh","-c",agent.command("sync_context")).redirectErrorStream(true).start()
        val output=process.inputStream.bufferedReader().readText();assertTrue(process.waitFor(10,TimeUnit.SECONDS))
        return process.exitValue() to output
    }
    @Test fun remoteManagedInstructionsRefreshWithoutChangingUnmanagedBytesOrInvokingCli() {
        var block="Owner preference\nGlobal rule"
        val agent=CloudCliAgent(api,fixture(),workspace.absolutePath) {block}
        val home=File(workspace,".mobile-harness/agents/fixture/home").apply {mkdirs()}
        val file=File(home,".AGENTS.md").apply {writeText("Original\r\n")}
        assertEquals(0,sync(agent).first)
        val first=file.readText();assertTrue(first.startsWith("Original\r\n"));assertTrue(first.contains(block))
        assertFalse(File(home.parentFile,"tmux.log").exists())
        assertEquals(0,sync(agent).first);assertEquals(first,file.readText())
        block="Updated preference";assertEquals(0,sync(agent).first);assertFalse(file.readText().contains("Global rule"));assertTrue(file.readText().contains(block))
        block="";assertEquals(0,sync(agent).first);assertEquals("Original\r\n",file.readText())
    }
    @Test fun remoteMalformedMarkersAndSymlinksFailBeforeLaunchAndPreserveFiles() {
        val agent=CloudCliAgent(api,fixture(),workspace.absolutePath) {"New rules"}
        val home=File(workspace,".mobile-harness/agents/fixture/home").apply {mkdirs()}
        val file=File(home,".AGENTS.md");val malformed="Owner text\n<!-- kage:owner-instructions:start -->\nKeep"
        file.writeText(malformed);assertNotEquals(0,sync(agent).first);assertEquals(malformed,file.readText())
        file.delete();val target=File(workspace,"outside").apply {writeText("Keep outside")}
        java.nio.file.Files.createSymbolicLink(file.toPath(),target.toPath())
        assertNotEquals(0,sync(agent).first);assertEquals("Keep outside",target.readText())
    }
    @Test fun failedMachineReasonAndFailedInstallerAreHonest()=runBlocking {
        val entry=fixture();val agent=CloudCliAgent(api,entry,workspace.absolutePath)
        machineState="failed:NO_CAPACITY"
        val machine=runCatching {agent.inspect()}.exceptionOrNull()!!.message!!
        assertTrue(machine.contains("failed:NO_CAPACITY"));assertTrue(machine.contains("Capacity unavailable"))
        machineState="ready"
        val bad=CloudCliAgent(api,CloudCliEntry(JSONObject(entry.data.toString()).put("install","echo vendor-install-failed >&2; exit 7")),workspace.absolutePath)
        assertTrue(runCatching {bad.install()}.exceptionOrNull()!!.message!!.contains("vendor-install-failed"))
    }
    @Test fun lineCliPtyStreamsInputAndDetachesWithoutKillingAgent()=runBlocking {
        // This is the same terminal attachment callback used by CloudPcModel.openCliTerminal.
        val line=CloudCliEntry(JSONObject(fixture().data.toString()).put("desktop",false))
        assertFalse(line.desktop)
        val received=LinkedBlockingQueue<JSONObject>();val stdout=LinkedBlockingQueue<String>();val detached=java.util.concurrent.atomic.AtomicBoolean(false)
        server.dispatcher=object: okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(r: RecordedRequest): MockResponse {
                assertEquals("/cloudpc/terminal?session=retained-cli",r.path)
                return MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
                    override fun onOpen(ws: WebSocket,response: Response) {ws.send("""{"type":"stdout","data":"real-cli-ready"}""")}
                    override fun onMessage(ws: WebSocket,text: String) {
                        val f=JSONObject(text);received.offer(f)
                        if(f.optString("type")=="stdin") ws.send(JSONObject().put("type","stdout").put("data","echo:"+f.getString("data")).toString())
                        if(f.optString("type")=="detach") detached.set(true)
                    }
                    override fun onClosing(ws: WebSocket,code: Int,reason: String) {ws.close(code,reason)}
                })
            }
        }
        var socket: PcSocket?=null
        val attach=cliTerminalAttachment(CloudCliAgent(api,line).terminalCommand()) {socket=it}
        val job=launch(Dispatchers.IO) {maintainPcSession(api,"terminal","retained-cli",{if(it.optString("type")=="stdout") stdout.offer(it.getString("data"))},{},attach,10)}
        assertEquals("real-cli-ready",withContext(Dispatchers.IO) {stdout.poll(5,TimeUnit.SECONDS)})
        assertTrue(received.poll(5,TimeUnit.SECONDS).getString("data").contains("python3 -c"))
        requireNotNull(socket).send(JSONObject().put("type","stdin").put("data","hello\n"))
        assertEquals("hello\n",received.poll(5,TimeUnit.SECONDS).getString("data"))
        job.cancelAndJoin()
        assertEquals("detach",received.poll(5,TimeUnit.SECONDS).getString("type"))
        assertTrue(detached.get())
        // Reattach by the retained id; no kill/signal/start/stop request is sent on viewer exit.
        val next=api.socket("terminal","retained-cli",{},{})
        next.close()
    }
}
