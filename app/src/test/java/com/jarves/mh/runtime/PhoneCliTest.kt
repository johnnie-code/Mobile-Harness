package com.jarves.mh.runtime

import org.junit.Test
import kotlinx.coroutines.launch
import org.junit.Assert.*

class PhoneCliTest {
    @Test fun miiiStartsWithCloudProviderWithoutAnOllamaDependencyAndKeepsSavedConfig() {
        val root=java.nio.file.Files.createTempDirectory("miii-defaults").toFile()
        val cli=PhoneClis.all.first {it.id=="miii"}
        preparePhoneCliDefaults(cli,root)
        val file=java.io.File(root,"root/.miii/config.json")
        val config=org.json.JSONObject(file.readText())
        assertEquals("anthropic",config.getString("provider"))
        assertEquals("ANTHROPIC_API_KEY",config.getJSONObject("providers").getJSONObject("anthropic").getString("apiKeyEnv"))
        file.writeText("{\"model\":\"existing-model\"}")
        preparePhoneCliDefaults(cli,root)
        assertEquals("existing-model",org.json.JSONObject(file.readText()).getString("model"))
    }

    @Test fun piStreamsPartialJsonFramesAndReportsProviderFailures() {
        val parser=PhoneCliOutputDecoder("pi","s")
        assertTrue(parser.feed("{\"type\":\"message_up").isEmpty())
        val output=parser.feed("""date","assistantMessageEvent":{"type":"text_delta","delta":"hello"}}"""+"\n")
        assertEquals("hello",(output.single() as com.jarves.mh.model.RuntimeEvent.AssistantDelta).text)
        parser.feed("""{"type":"message_end","message":{"stopReason":"error","errorMessage":"Sign-in expired"}}""",final=true)
        assertEquals("Sign-in expired",parser.failure)
    }

    @Test fun guestLaunchKeepsPromptOneArgumentAndCredentialsOutOfCommand() {
        PhoneClis.all.forEach { cli ->
            val prompt="fix files; $(not-a-command)\nthen test"
            val args=cli.command(prompt)
            assertTrue(args.first().startsWith("/opt/mh-agents/${cli.id}/"))
            assertEquals(prompt,args.last())
            assertFalse(args.joinToString().contains("a-secret"))
            assertTrue(cli.environment("a-secret").values.contains("a-secret"))
            assertTrue(args.contains(if(cli.id=="pi") "--print" else if(cli.id=="copilot") "--silent" else if(cli.id=="crush") "run" else "-p"))
        }
    }
    @Test fun eachAdapterHasFullRegistryTokenScope() {
        PhoneClis.all.forEach { assertTrue(it.id in com.jarves.mh.capabilities.AgentToolAccess.harnesses) }
        val tokens=PhoneClis.all.map { com.jarves.mh.capabilities.AgentToolAccess.scopedToken("test-secret",it.id) }
        assertEquals(tokens.size,tokens.distinct().size)
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk=[34])
class PhoneGuestSessionTest {
    @org.junit.Test fun nativeSessionStreamsAndCompletesThroughGuestWithDurableWorkspace() = kotlinx.coroutines.runBlocking {
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val root=java.nio.file.Files.createTempDirectory("guest-test").toFile()
        val cli=PhoneClis.all.first()
        java.io.File(root,"opt/mh-agents/${cli.id}/.ready").apply { parentFile.mkdirs(); writeText("installed") }
        var launchPath=""; var launchWorkspace: java.io.File?=null; var launchCommand=listOf<String>()
        val guest=object: PhoneGuestLauncher {
            override val rootfs=root
            override fun launch(workspace: java.io.File, guestPath: String, environment: Map<String,String>, command: List<String>, output: java.io.File): Process {
                launchPath=guestPath; launchWorkspace=workspace; launchCommand=command
                assertEquals("test-login",environment["ANTHROPIC_API_KEY"])
                output.writeText("""{"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"Hello from the guest"}}"""+"\n")
                java.io.File(workspace,"result.txt").writeText("saved")
                return ProcessBuilder("true").start().also { it.waitFor() }
            }
        }
        val review=java.lang.reflect.Proxy.newProxyInstance(RuntimeBridge::class.java.classLoader,arrayOf(RuntimeBridge::class.java)) {_,_,_-> null } as RuntimeBridge
        val bridge=PhoneCliRuntime(app,cli,{"test-login"},review,guest)
        val events=mutableListOf<com.jarves.mh.model.RuntimeEvent>()
        val collector=launch(start=kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { bridge.events.collect { events+=it } }
        val id=bridge.startSession("phone-test","pi-sessions",com.jarves.mh.model.ProjectKind.PROJECT,"Build it",emptyList(),com.jarves.mh.model.ProviderProfile(com.jarves.mh.model.ProviderKind.ANTHROPIC))
        kotlinx.coroutines.yield(); collector.cancel()
        assertEquals("/workspace/pi-sessions",launchPath)
        assertEquals(java.io.File(app.filesDir,"workspaces/phone-test").canonicalFile,launchWorkspace!!.canonicalFile)
        assertEquals("saved",java.io.File(launchWorkspace,"result.txt").readText())
        assertTrue(launchCommand.last().contains("Build it"))
        assertTrue(events.any { it is com.jarves.mh.model.RuntimeEvent.SessionStarted && it.sessionId==id })
        assertTrue(events.any { it is com.jarves.mh.model.RuntimeEvent.AssistantDelta && it.text=="Hello from the guest" })
        assertTrue(events.any { it is com.jarves.mh.model.RuntimeEvent.FilesChanged })
        assertTrue(events.any { it is com.jarves.mh.model.RuntimeEvent.SessionCompleted })
        assertFalse(events.any { it is com.jarves.mh.model.RuntimeEvent.SessionFailed })
    }
}
