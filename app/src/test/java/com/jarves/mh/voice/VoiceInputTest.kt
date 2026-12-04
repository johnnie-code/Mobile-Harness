package com.jarves.mh.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceInputTest {
    private class Engine: VoiceEngine {
        val partials=mutableListOf<(String)->Unit>();val finals=mutableListOf<(String)->Unit>();val errors=mutableListOf<(String)->Unit>()
        var finishes=0;var cancels=0;var unavailable=false
        override fun start(partial: (String)->Unit,final: (String)->Unit,error: (String)->Unit) {if(unavailable)error("No service");partials+=partial;finals+=final;errors+=error}
        override fun finish() {finishes++}
        override fun cancel() {cancels++}
    }
    @Test fun partialIsVisibleButOnlyFinalTextReachesDraftOnce() {
        val engine=Engine();val texts=mutableListOf<String>();val voice=VoiceInput(engine,texts::add)
        voice.begin();engine.partials.single()("in progress");assertEquals("in progress",voice.state.value.partial);assertTrue(texts.isEmpty())
        voice.finish();assertEquals(VoicePhase.PROCESSING,voice.state.value.phase);assertEquals(1,engine.finishes)
        engine.finals.single()(" Finished words ");engine.finals.single()("duplicate")
        assertEquals(listOf("Finished words"),texts);assertEquals(VoicePhase.IDLE,voice.state.value.phase)
    }
    @Test fun cancellationAndOldCallbacksCannotChangeNextDraft() {
        val engine=Engine();val texts=mutableListOf<String>();val voice=VoiceInput(engine,texts::add)
        voice.begin();voice.cancel();engine.finals[0]("cancelled words");assertTrue(texts.isEmpty())
        voice.begin();engine.errors[0]("stale error");engine.partials[0]("stale words");engine.finals[0]("stale final")
        assertEquals(VoicePhase.LISTENING,voice.state.value.phase);assertEquals("",voice.state.value.partial)
        engine.finals[1]("current");assertEquals(listOf("current"),texts)
    }
    @Test fun errorTimeoutAndEmptyResultsPreserveDraftAndAllowRetry() {
        val engine=Engine();val texts=mutableListOf<String>();val voice=VoiceInput(engine,texts::add)
        voice.begin();voice.fail("Timed out; retry");assertEquals(VoicePhase.FAILED,voice.state.value.phase);assertTrue(texts.isEmpty())
        voice.begin();engine.finals.last()("  ");assertEquals(VoicePhase.FAILED,voice.state.value.phase)
        voice.begin();engine.errors.last()("Network unavailable");assertEquals("Network unavailable",voice.state.value.error)
        voice.begin();engine.finals.last()("Retry succeeded");assertEquals(listOf("Retry succeeded"),texts)
    }
    @Test fun repeatedPressCannotStartOverlappingRecognition() {
        val engine=Engine();val voice=VoiceInput(engine) {}
        voice.begin();voice.begin();assertEquals(1,engine.finals.size)
        voice.finish();voice.begin();assertEquals(1,engine.finals.size)
        voice.cancel();voice.begin();assertEquals(2,engine.finals.size)
    }
}
