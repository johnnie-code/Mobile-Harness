package com.jarves.mh.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarves.mh.voice.*
import kotlinx.coroutines.delay

@Composable internal fun HoldToTalk(transcript: (String)->Unit) = HoldToTalk(false,transcript)

@Composable internal fun HoldToTalk(compact:Boolean,transcript: (String)->Unit) {
    val context=LocalContext.current
    val latest by rememberUpdatedState(transcript)
    val engine=remember(context) {AndroidVoiceEngine(context)}
    val voice=remember(engine) {VoiceInput(engine) {latest(it)}}
    val state by voice.state.collectAsState()
    var info by remember {mutableStateOf(false)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {allowed->
        if(allowed)voice.ready("Microphone permission granted. Hold to talk again to start.") else voice.fail("Microphone permission was denied. Enable it in app settings, then hold to talk again.")
    }
    fun start() {
        when {
            ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED->permission.launch(Manifest.permission.RECORD_AUDIO)
            !engine.available->voice.fail("No Android speech service is available. Install or enable a speech service in Android settings, then retry.")
            else->voice.begin()
        }
    }
    fun activate() {if(state.phase==VoicePhase.LISTENING)voice.finish() else if(state.phase!=VoicePhase.PROCESSING)start()}
    val lifecycle=LocalLifecycleOwner.current
    DisposableEffect(voice,lifecycle) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_STOP)voice.cancel()}
        lifecycle.lifecycle.addObserver(observer)
        onDispose {lifecycle.lifecycle.removeObserver(observer);voice.cancel()}
    }
    LaunchedEffect(state.phase) {if(state.phase==VoicePhase.PROCESSING) {delay(20_000);voice.fail("Speech input timed out. Hold to talk to start a new recording.")}}
    Column {
      Row {
        Surface(shape=if(compact)CircleShape else RoundedCornerShape(KageRadius.small),color=if(compact)androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.surface,border=if(compact)null else BorderStroke(KageSize.border,MaterialTheme.colorScheme.outlineVariant),modifier=Modifier
            .weight(1f,fill=false).then(if(compact)Modifier.size(48.dp)else Modifier.heightIn(min=KageSize.control))
            .semantics {role=Role.Button;contentDescription=if(compact)"Dictate message"else "Hold to talk";onClick(label="Start or finish dictation") {activate();true};stateDescription=state.phase.name.lowercase()}
            .onKeyEvent {if(it.type==KeyEventType.KeyUp && it.key in listOf(Key.Enter,Key.Spacebar)) {activate();true}else false}.focusable()
            .pointerInput(voice) {detectTapGestures(onPress={
                start();val released=tryAwaitRelease();if(released)voice.finish() else voice.cancel()
            })}) {
            if(compact)Box(contentAlignment=Alignment.Center,modifier=Modifier.fillMaxSize()){Icon(if(state.phase==VoicePhase.LISTENING)Icons.Default.Stop else Icons.Default.Mic,null,Modifier.size(21.dp))} else Text(when(state.phase) {VoicePhase.LISTENING->"Listening · release to finish";VoicePhase.PROCESSING->"Transcribing…";VoicePhase.CANCELLED->"Cancelled · hold to retry";else->"Hold to talk"},modifier=Modifier.padding(horizontal=KageSpace.sm,vertical=KageSpace.sm),style=MaterialTheme.typography.labelLarge)
        }
        if(!compact) IconButton(onClick={info=true},modifier=Modifier.size(KageSize.control)) {Icon(Icons.Default.Info,contentDescription="Speech input settings")}
      }
    }

    val feedback=state.phase==VoicePhase.PROCESSING || state.error.isNotBlank() || state.notice.isNotBlank()
    if(info || feedback) KageSheet(onDismiss={info=false;if(feedback)voice.cancel()}) {
        Text(if(state.phase==VoicePhase.PROCESSING)"Transcribing speech" else "Speech input",style=MaterialTheme.typography.titleLarge)
        if(state.phase==VoicePhase.PROCESSING) {CircularProgressIndicator();Text(state.partial.ifBlank {"Waiting for the Android speech service…"});TextButton(onClick={voice.cancel();info=false},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Cancel dictation")}}
        if(state.error.isNotBlank())Text(state.error,color=MaterialTheme.colorScheme.error)
        if(state.notice.isNotBlank())Text(state.notice)
        Text("Hold to record, release to transcribe. With a keyboard or screen reader, activate once to start and again to finish. Text is added to the draft for review; it is never sent automatically.")
        Text(if(engine.onDevice)"Uses Android’s available on-device recognizer. kage does not save audio." else "Uses your Android speech service and requests offline recognition. The service may use the network; kage cannot guarantee offline recognition and does not save audio.")
        OutlinedButton(onClick={runCatching {context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}")))}.onFailure {voice.fail("Android settings couldn’t open. Open this app’s permissions from Android Settings and retry.")}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("App microphone permission")}
        TextButton(onClick={info=false;if(feedback)voice.cancel()},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Close")}
    }
}
