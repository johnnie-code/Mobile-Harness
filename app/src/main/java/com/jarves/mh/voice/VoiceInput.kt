package com.jarves.mh.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class VoicePhase { IDLE, LISTENING, PROCESSING, CANCELLED, FAILED }
internal data class VoiceState(val phase: VoicePhase=VoicePhase.IDLE,val partial: String="",val error: String="",val notice: String="")
internal interface VoiceEngine {
    fun start(partial: (String)->Unit,final: (String)->Unit,error: (String)->Unit)
    fun finish()
    fun cancel()
}
/** Final text goes to the draft exactly once; partial/cancel/error never submit or append text. */
internal class VoiceInput(private val engine: VoiceEngine,private val transcript: (String)->Unit) {
    private val mutable=MutableStateFlow(VoiceState())
    val state=mutable.asStateFlow()
    private var generation=0
    fun begin() {
        if(mutable.value.phase in setOf(VoicePhase.LISTENING,VoicePhase.PROCESSING))return
        val turn=++generation;mutable.value=VoiceState(VoicePhase.LISTENING)
        fun active()=generation==turn && mutable.value.phase in setOf(VoicePhase.LISTENING,VoicePhase.PROCESSING)
        try {engine.start({if(active())mutable.value=mutable.value.copy(partial=it)}, {text->
            if(active()) {
                if(text.isBlank())fail("No speech was recognized. Hold to talk and try again.")
                else {mutable.value=VoiceState();engine.cancel();transcript(text.trim())}
            }
        }, {if(active())fail(it)})} catch(e: Exception) {fail("Speech input couldn’t start. Check microphone permission and your Android speech service, then try again.")}
    }
    fun finish() {if(mutable.value.phase==VoicePhase.LISTENING) {mutable.value=mutable.value.copy(phase=VoicePhase.PROCESSING);try {engine.finish()}catch(e: Exception) {fail("Speech input couldn’t finish. Hold to talk and try again.")}}}
    fun ready(message: String) {generation++;engine.cancel();mutable.value=VoiceState(notice=message)}
    fun cancel() {generation++;engine.cancel();mutable.value=VoiceState(VoicePhase.CANCELLED)}
    fun fail(reason: String) {generation++;engine.cancel();mutable.value=VoiceState(VoicePhase.FAILED,error=reason)}
}

internal class AndroidVoiceEngine(private val context: Context): VoiceEngine {
    private var recognizer: SpeechRecognizer?=null
    val onDevice get()=Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    val available get()=onDevice || SpeechRecognizer.isRecognitionAvailable(context)
    override fun start(partial: (String)->Unit,final: (String)->Unit,error: (String)->Unit) {
        check(available)
        cancel()
        val engine=if(onDevice)SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer=engine
        engine.setRecognitionListener(object: RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(code: Int) {error(when(code) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS->"Microphone permission is missing. Allow it in app settings and try again."
                SpeechRecognizer.ERROR_NETWORK,SpeechRecognizer.ERROR_NETWORK_TIMEOUT->"The Android speech service couldn’t connect. Check your connection or install an on-device speech model, then retry."
                SpeechRecognizer.ERROR_NO_MATCH,SpeechRecognizer.ERROR_SPEECH_TIMEOUT->"No speech was recognized. Hold to talk and try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY->"The speech service is busy. Wait a moment and hold to talk again."
                else->"Android speech input failed (code $code). Check your speech service and try again."
            })}
            override fun onResults(results: Bundle?) {final(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())}
            override fun onPartialResults(results: Bundle?) {partial(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())}
            override fun onEvent(eventType: Int,params: Bundle?) {}
        })
        engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true))
    }
    override fun finish() {recognizer?.stopListening()}
    override fun cancel() {recognizer?.let {runCatching {it.cancel()};it.destroy()};recognizer=null}
}
