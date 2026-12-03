package com.jarves.mh.runtime

import com.jarves.mh.model.RuntimeEvent
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MimoTurnTest {
    private class Transport : MimoTurnTransport {
        val queue = LinkedBlockingQueue<JSONObject>()
        var subscribed = false
        var cancelled = false
        var promptCount = 0
        var onPrompt: () -> Unit = {}
        override fun events(consume: (JSONObject) -> Boolean) {
            subscribed = true
            if (!consume(JSONObject().put("type", "server.connected"))) return
            while (!cancelled) {
                val event = queue.poll(5, TimeUnit.SECONDS) ?: error("Test stream timed out")
                if (!consume(event)) return
            }
        }
        override fun prompt(session: String, text: String, model: MimoModel) {
            check(subscribed) { "Prompt sent before subscription" }
            assertEquals("ses_1", session)
            promptCount++
            onPrompt()
        }
        override fun cancel() { cancelled = true; queue.offer(JSONObject()) }
        fun event(type: String, props: String) { queue.put(JSONObject().put("type",type).put("properties",JSONObject(props))) }
        fun status(value: String) = event("session.status", """{"sessionID":"ses_1","status":{"type":"$value"}}""")
    }
    private val model = MimoModel("anthropic", "actual-model", "Actual model")
    @Test fun subscribesBeforePromptAndCompletesOnlyAfterBusyIdle() = runBlocking {
        val transport = Transport()
        val output = mutableListOf<RuntimeEvent>()
        transport.onPrompt = {
            transport.status("idle") // stale initial idle is not completion
            transport.status("busy")
            transport.event("message.updated", """{"info":{"sessionID":"ses_1","id":"a1","role":"assistant"}}""")
            transport.event("message.part.delta", """{"sessionID":"ses_1","messageID":"a1","partID":"p1","field":"text","delta":"Real text"}""")
            transport.status("idle")
        }
        MimoTurn(transport).run("ses_1","local","Prompt",model,{false}) { output.add(it) }
        assertEquals("Real text", (output.single() as RuntimeEvent.AssistantSnapshot).text)
        assertEquals(1,transport.promptCount)
        assertTrue(transport.cancelled)
    }
    @Test fun apiErrorFailsAndCleansUpInsteadOfCompleting() = runBlocking {
        val transport = Transport()
        transport.onPrompt = { transport.event("session.error", """{"sessionID":"ses_1","error":{"name":"APIError","data":{"message":"Account unavailable"}}}""") }
        val failure = runCatching { MimoTurn(transport).run("ses_1","local","Prompt",model,{false}) {} }.exceptionOrNull()
        assertEquals("Account unavailable",failure?.message)
        assertTrue(transport.cancelled)
    }
    @Test fun stopBeforePromptSendsNothingAndClosesStream() = runBlocking {
        val transport = Transport()
        val failure = runCatching { MimoTurn(transport).run("ses_1","local","Prompt",model,{true}) {} }.exceptionOrNull()
        assertNotNull(failure)
        assertEquals(0,transport.promptCount)
        assertTrue(transport.cancelled)
    }
    @Test fun unsupportedQuestionFailsClearlyInsteadOfHangingOrAnsweringForUser() = runBlocking {
        val transport = Transport()
        transport.onPrompt = { transport.event("question.asked", """{"sessionID":"ses_1","id":"question_1"}""") }
        val failure = runCatching { MimoTurn(transport).run("ses_1","local","Prompt",model,{false}) {} }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().contains("Question forms are not supported"))
        assertTrue(transport.cancelled)
    }
    @Test fun streamFailureDoesNotReportSuccessOrReplayPrompt() = runBlocking {
        val transport = object : MimoTurnTransport {
            var prompts = 0
            var cancelled = false
            override fun events(consume: (JSONObject) -> Boolean) { consume(JSONObject().put("type","server.connected")); error("Disconnected") }
            override fun prompt(session: String,text: String,model: MimoModel) { prompts++ }
            override fun cancel() { cancelled=true }
        }
        val failure = runCatching { MimoTurn(transport).run("ses_1","local","Prompt",model,{false}) {} }.exceptionOrNull()
        assertNotNull(failure)
        assertTrue(transport.prompts<=1)
        assertTrue(transport.cancelled)
    }
}
