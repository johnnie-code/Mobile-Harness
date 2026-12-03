package com.jarves.mh.runtime

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class AgentSetupProbeTest {
    private fun bridge(id: String, respond: (List<String>)->String): PhoneCliRuntime {
        val root=Files.createTempDirectory("setup-probe").toFile()
        val cli=PhoneClis.all.single {it.id==id}
        File(root,"opt/mh-agents/$id/.ready").apply {parentFile.mkdirs();writeText("installed")}
        val guest=object: PhoneGuestLauncher {
            override val rootfs=root
            override fun launch(workspace: File,guestPath: String,environment: Map<String,String>,command: List<String>,output: File): Process {
                assertEquals("/workspace/connection-test",guestPath)
                assertTrue(workspace.path.contains("cache/probe-"))
                assertEquals(cli.requiresKey,environment.values.contains("form-secret"))
                output.writeText(respond(command))
                return ProcessBuilder("true").start().also {it.waitFor()}
            }
        }
        val review=java.lang.reflect.Proxy.newProxyInstance(RuntimeBridge::class.java.classLoader,arrayOf(RuntimeBridge::class.java)) {_,_,_-> null} as RuntimeBridge
        return PhoneCliRuntime(RuntimeEnvironment.getApplication(),cli,{error("Probe read saved credentials")},review,guest)
    }
    @Test fun everyGuestProbeUsesEnteredCredentialAndRequiresAnActualReply() = runBlocking {
        PhoneClis.all.forEach {cli ->
            val runtime=bridge(cli.id) {command ->
                val marker=Regex("MH_OK_[a-z0-9]+").find(command.last())!!.value
                when(cli.id) {
                    "pi" -> """{"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"$marker"}}"""
                    "opencode","kilo" -> """{"type":"text","part":{"text":"$marker"}}"""
                    else -> marker
                }
            }
            assertTrue(runtime.testConnection(if(cli.requiresKey) "form-secret" else "","chosen-model").contains("replied"))
        }
    }
    @Test fun exitZeroWithoutTheRequestedReplyDoesNotBecomeVerified() = runBlocking {
        val runtime=bridge("crush") {"Credential rejected"}
        try {runtime.testConnection("form-secret","model");fail("Rejected credential was accepted")}
        catch(expected: IllegalStateException) {assertTrue(expected.message!!.contains("Credential rejected"))}
    }
    @Test fun mimoDefaultSelectionSurvivesSavingAnEmptyOptionalOverride() {
        val review=java.lang.reflect.Proxy.newProxyInstance(RuntimeBridge::class.java.classLoader,arrayOf(RuntimeBridge::class.java)) {_,_,_-> null} as RuntimeBridge
        val runtime=MimoRuntimeBridge(RuntimeEnvironment.getApplication(),{"saved-key"},review,{null},{_,_->})
        runtime.selectModel("anthropic/chosen-model")
        assertEquals("anthropic/chosen-model",runtime.selectedModel())
        runtime.selectModel("")
        assertNull(runtime.selectedModel())
        val schema=com.jarves.mh.model.agentSetupSchema("mimo","MiMo","",requiresKey=true)
        assertTrue(schema.errors(mapOf("secret" to "saved-key")).isEmpty())
    }

}
