package com.jarves.mh.cloudpc

import androidx.compose.ui.Alignment
import com.jarves.mh.ui.KageSpace
import com.jarves.mh.ui.OperationProgress

import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.GestureDetector
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable fun CloudPcScreen(model: CloudPcModel = viewModel(), initialTab: String = "Control", initialCli: String = "freebuff") {
    val state by model.state.collectAsState()
    var tab by remember { mutableStateOf(initialTab) }
    var showLogs by remember { mutableStateOf(false) }
    var confirmAction by remember { mutableStateOf("") }
    val navigation=com.jarves.mh.ui.LocalKageNavigation.current
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().verticalScroll(rememberScrollState()).padding(KageSpace.lg),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick=navigation.openDrawer) {Text("History")}
            Text("Cloud PC",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
            TextButton(onClick={showLogs=true}) {Text("Logs")}
        }
        Text("Your persistent Linux workspace",color=MaterialTheme.colorScheme.onSurfaceVariant)
        CloudPcConnection(model, state)
        CloudPcPlay(state, model::requestDesktop)
        if(state.pendingDesktop) TextButton(onClick=model::cancelDesktopOpen,modifier=Modifier.heightIn(min=48.dp)) { Text("Cancel opening desktop") }
        if(state.actionFailed) TextButton(onClick={model.action(state.lastAction)},modifier=Modifier.heightIn(min=48.dp)) { Text("Try again") }
        if(state.restarted) Text("The machine restarted. Reconnecting to the shared desktop; previous processes may have exited.",color=MaterialTheme.colorScheme.error)
        if(state.error.isNotBlank()) SelectionContainer { Text(state.error,color=MaterialTheme.colorScheme.error) }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Control","Terminal","Files","Monitor","Agent","SSH").forEach { name -> FilterChip(selected=tab==name,onClick={tab=name},label={Text(name)}) }
        }
        when(tab) {
            "Control" -> {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button(enabled=!state.actionBusy,onClick={model.action("start")},modifier=Modifier.weight(1f).heightIn(min=48.dp)) {Text("Start")}
                    OutlinedButton(enabled=!state.actionBusy,onClick={confirmAction="stop"},modifier=Modifier.weight(1f).heightIn(min=48.dp)) {Text("Stop")}
                    OutlinedButton(enabled=!state.actionBusy,onClick={confirmAction="restart"},modifier=Modifier.weight(1f).heightIn(min=48.dp)) {Text("Restart")}
                }
                if(state.actionBusy) OperationProgress("Requesting ${state.lastAction} · awaiting server response…")
                com.jarves.mh.ui.SettingsSection("Machine", "Live server status") {
                    (listOf("state","uptime","disk_use","last_heartbeat","last_error") + listOf("cpu_count","memory_total","disk_total").filter {state.status.has(it)}).forEach { key ->
                        Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                            Text(key.replace('_',' ').replaceFirstChar {it.uppercase()},style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.weight(1f))
                            Text(state.status.opt(key)?.toString() ?: "—",style=MaterialTheme.typography.bodySmall,modifier=Modifier.weight(1f))
                        }
                    }
                }
                Text("SSH uses the Cloud PC control-plane tunnel; no direct host/port is available. See SSH for server support and key-only access.")
                Text("Leaving the desktop keeps your machine and agents running.",style=MaterialTheme.typography.bodySmall)
            }
            "Terminal" -> TerminalPanel(model,state)
            "Files" -> FilesPanel(model)
            "Monitor" -> MonitorPanel(model)
            "Agent" -> AgentPanel(model,state)

            "SSH" -> SshPanel(state.status)
        }
    }
    if(showLogs)com.jarves.mh.ui.KageSheet(onDismiss={showLogs=false}) {
        Text("Connection & logs",style=MaterialTheme.typography.titleLarge)
        SelectionContainer {Text(listOf(state.serverUrl,state.connection,state.actionResult,state.diagnostic,state.error,state.log.ifBlank {"No session logs yet."},state.status.toString(2)).filter {it.isNotBlank()}.joinToString("\n\n"),modifier=Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall)}
    }
    if(confirmAction.isNotBlank()) AlertDialog(onDismissRequest={confirmAction=""},title={Text("${confirmAction.replaceFirstChar { it.uppercase() }} Cloud PC?")},text={Text("Running work and unsaved changes may be interrupted.")},confirmButton={TextButton(onClick={model.action(confirmAction);confirmAction=""}) { Text("Confirm") }},dismissButton={TextButton(onClick={confirmAction=""}) { Text("Cancel") }})
    if(state.desktop) Dialog(onDismissRequest=model::exitDesktop,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        DesktopSurface(state,model::desktop,model::exitDesktop)
    }
}

@Composable fun CloudPcPlay(state: PcState,onPlay: ()->Unit) {
    Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            com.jarves.mh.ui.KageChip(state.status.optString("state","unknown"))
            Text(state.connection)
            FilledTonalButton(onClick=onPlay,enabled=!state.actionBusy && !state.pendingDesktop,modifier=Modifier.fillMaxWidth().heightIn(min=60.dp)) { Text(if(state.pendingDesktop) "Waiting for machine to be ready…" else "▶  Play · Open desktop") }
            if(state.pendingDesktop) OperationProgress("Starting machine · the desktop will open when ready")
        }
    }
}

@Composable fun DesktopSurface(state: PcState,send: (JSONObject)->Unit,exit: ()->Unit) {
    var controls by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    var desktopView by remember { mutableStateOf<DesktopView?>(null) }
    val context=LocalContext.current
    val view=androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        val window=(view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        window?.let { androidx.core.view.WindowCompat.setDecorFitsSystemWindows(it,false); androidx.core.view.WindowCompat.getInsetsController(it,it.decorView).apply { systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) } }
        val focusListener=android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused -> if(focused && window!=null) androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose { if(view.viewTreeObserver.isAlive)view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener); window?.let { androidx.core.view.WindowCompat.getInsetsController(it,it.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) } }
    }
    BackHandler(onBack=exit)
    Surface(color=androidx.compose.ui.graphics.Color.Black,modifier=Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory={ DesktopView(it,send).also { v -> desktopView=v } },update={it.frame=state.image; it.invalidate()},modifier=Modifier.fillMaxSize().testTag("desktop-surface"))
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(KageSpace.md)) {
                if(!controls) FilledTonalButton(onClick={controls=true},modifier=Modifier.align(Alignment.End).heightIn(min=48.dp)) { Text("Controls") }
                if(controls) Surface(shape=MaterialTheme.shapes.large, color=MaterialTheme.colorScheme.surface, tonalElevation=KageSpace.xs) {
                    DesktopControls(state,exit,{controls=false},{desktopView?.keyboard()},{desktopView?.resetZoom()},send,
                        { val manager=context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val text=manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().take(65536)
                            send(JSONObject().put("type","clipboard").put("text",text)) },
                        { (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Cloud PC",state.clipboard)) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun DesktopControls(state: PcState,exit: ()->Unit,hide: ()->Unit,keyboard: ()->Unit,fit: ()->Unit,
    send: (JSONObject)->Unit,sendClipboard: ()->Unit,copyRemote: ()->Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(KageSpace.md),verticalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
            Button(onClick=exit,modifier=Modifier.heightIn(min=48.dp)) { Text("Exit desktop") }
            OutlinedButton(onClick=hide,modifier=Modifier.heightIn(min=48.dp)) { Text("Hide controls") }
        }
        Text(state.desktopConnection,color=MaterialTheme.colorScheme.onSurface)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            TextButton(onClick=keyboard,modifier=Modifier.heightIn(min=48.dp)) { Text("Keyboard") }
            TextButton(onClick=fit,modifier=Modifier.heightIn(min=48.dp)) { Text("Fit") }
            listOf("Enter" to 0xff0d,"Esc" to 0xff1b).forEach { (label,key) ->
                TextButton(onClick={send(JSONObject().put("type","key").put("key",key).put("down",true));send(JSONObject().put("type","key").put("key",key).put("down",false))},modifier=Modifier.heightIn(min=48.dp)) { Text(label) }
            }
            TextButton(onClick=sendClipboard,modifier=Modifier.heightIn(min=48.dp)) { Text("Send clipboard") }
            TextButton(onClick=copyRemote,modifier=Modifier.heightIn(min=48.dp)) { Text("Copy remote") }
        }
        Text("Tap click · hold right click · drag · two fingers scroll · pinch zoom",style=MaterialTheme.typography.bodySmall)
        if(state.image==null) Text("Waiting for a real framebuffer. ${state.desktopConnection}",style=MaterialTheme.typography.bodySmall)
    }
}

class DesktopView(context: android.content.Context,private val send: (JSONObject)->Unit): View(context) {
    var frame: android.graphics.Bitmap?=null
    private var zoom=1f
    private var offsetX=0f; private var offsetY=0f
    private var fit=1f; private var left=0f; private var top=0f
    private var dragging=false; private var multi=false
    private var lastX=0f; private var lastY=0f
    private val scale=ScaleGestureDetector(context,object: ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val previous=zoom; zoom=(zoom*detector.scaleFactor).coerceIn(1f,4f)
            val ratio=zoom/previous
            offsetX=(detector.focusX-width/2)-(detector.focusX-width/2-offsetX)*ratio
            offsetY=(detector.focusY-height/2)-(detector.focusY-height/2-offsetY)*ratio
            invalidate(); return true
        }
    })
    private fun point(x: Float,y: Float): Pair<Int,Int> {
        val b=frame ?: return 0 to 0
        return ((x-left)/(fit*zoom)).toInt().coerceIn(0,b.width-1) to ((y-top)/(fit*zoom)).toInt().coerceIn(0,b.height-1)
    }
    private fun pointer(x: Float,y: Float,buttons: Int) { val p=point(x,y); send(CloudPcClient.pointer(p.first,p.second,buttons)) }
    private val gestures=GestureDetector(context,object: GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent)=true
        override fun onSingleTapUp(e: MotionEvent): Boolean { if(!multi) { pointer(e.x,e.y,1); pointer(e.x,e.y,0); requestFocus() }; return true }
        override fun onLongPress(e: MotionEvent) { if(!multi) { pointer(e.x,e.y,4); pointer(e.x,e.y,0); keyboard() } }
        override fun onScroll(e1: MotionEvent?,e2: MotionEvent,distanceX: Float,distanceY: Float): Boolean {
            if(e2.pointerCount==1 && !multi) { if(!dragging && e1!=null) pointer(e1.x,e1.y,1); dragging=true; pointer(e2.x,e2.y,1) }; return true
        }
    })
    init { isFocusable=true; isFocusableInTouchMode=true; contentDescription="Cloud PC live desktop" }
    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        frame?.let { b -> fit=minOf(width.toFloat()/b.width,height.toFloat()/b.height); offsetX=offsetX.coerceIn(-((b.width*fit*zoom-width)/2).coerceAtLeast(0f),((b.width*fit*zoom-width)/2).coerceAtLeast(0f)); offsetY=offsetY.coerceIn(-((b.height*fit*zoom-height)/2).coerceAtLeast(0f),((b.height*fit*zoom-height)/2).coerceAtLeast(0f)); left=(width-b.width*fit*zoom)/2+offsetX; top=(height-b.height*fit*zoom)/2+offsetY
            canvas.save(); canvas.translate(left,top); canvas.scale(fit*zoom,fit*zoom); canvas.drawBitmap(b,0f,0f,null); canvas.restore()
        }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN) { multi=false; dragging=false }
        scale.onTouchEvent(event)
        if(event.pointerCount>1) {
            multi=true
            if(dragging) { pointer(event.x,event.y,0); dragging=false }
            val x=(event.getX(0)+event.getX(1))/2; val y=(event.getY(0)+event.getY(1))/2
            if(event.actionMasked==MotionEvent.ACTION_MOVE && !scale.isInProgress) { val p=point(x,y); send(JSONObject().put("type","scroll").put("dx",(lastX-x).toInt()).put("dy",(lastY-y).toInt()).put("x",p.first).put("y",p.second)) }
            lastX=x; lastY=y
        } else gestures.onTouchEvent(event)
        if(event.actionMasked==MotionEvent.ACTION_UP || event.actionMasked==MotionEvent.ACTION_CANCEL) { if(dragging) pointer(event.x,event.y,0); dragging=false }
        return true
    }
    fun resetZoom() { zoom=1f; offsetX=0f; offsetY=0f; invalidate() }
    fun keyboard() { requestFocus(); (context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(this,InputMethodManager.SHOW_IMPLICIT) }
    override fun onCheckIsTextEditor()=true
    private fun key(k: Int) { send(JSONObject().put("type","key").put("key",k).put("down",true)); send(JSONObject().put("type","key").put("key",k).put("down",false)) }
    private fun keysym(event: android.view.KeyEvent): Int = when(event.keyCode) {
        android.view.KeyEvent.KEYCODE_ENTER->0xff0d; android.view.KeyEvent.KEYCODE_DEL->0xff08
        android.view.KeyEvent.KEYCODE_TAB->0xff09; android.view.KeyEvent.KEYCODE_ESCAPE->0xff1b
        android.view.KeyEvent.KEYCODE_DPAD_LEFT->0xff51; android.view.KeyEvent.KEYCODE_DPAD_UP->0xff52
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT->0xff53; android.view.KeyEvent.KEYCODE_DPAD_DOWN->0xff54
        android.view.KeyEvent.KEYCODE_CTRL_LEFT->0xffe3; android.view.KeyEvent.KEYCODE_CTRL_RIGHT->0xffe4
        android.view.KeyEvent.KEYCODE_SHIFT_LEFT->0xffe1; android.view.KeyEvent.KEYCODE_SHIFT_RIGHT->0xffe2
        android.view.KeyEvent.KEYCODE_ALT_LEFT->0xffe9; android.view.KeyEvent.KEYCODE_ALT_RIGHT->0xffea
        else->event.unicodeChar.let { if(it>255) 0x01000000 or it else it }
    }
    private fun hardware(event: android.view.KeyEvent): Boolean {
        val k=keysym(event); if(k==0) return false
        send(JSONObject().put("type","key").put("key",k).put("down",event.action==android.view.KeyEvent.ACTION_DOWN)); return true
    }
    override fun onKeyDown(keyCode: Int,event: android.view.KeyEvent)=hardware(event) || super.onKeyDown(keyCode,event)
    override fun onKeyUp(keyCode: Int,event: android.view.KeyEvent)=hardware(event) || super.onKeyUp(keyCode,event)
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions=EditorInfo.IME_FLAG_NO_EXTRACT_UI
        return object: BaseInputConnection(this,false) {
            private var composing=""
            private fun sendText(value: CharSequence?) { value?.toString()?.codePoints()?.forEach { key(if(it<=255) it else 0x01000000 or it) } }
            override fun setComposingText(text: CharSequence?,newCursorPosition: Int): Boolean { composing=text?.toString().orEmpty(); return true }
            override fun finishComposingText(): Boolean { sendText(composing); composing=""; return true }
            override fun commitText(text: CharSequence?,newCursorPosition: Int): Boolean { composing=""; sendText(text); return true }
            override fun deleteSurroundingText(beforeLength: Int,afterLength: Int): Boolean {
                if(composing.isNotEmpty()) composing=composing.dropLast(beforeLength.coerceAtLeast(0))
                else repeat(beforeLength.coerceIn(0,100)) { key(0xff08) }; return true
            }
            override fun performEditorAction(editorAction: Int): Boolean { key(0xff0d); return true }
            override fun sendKeyEvent(event: android.view.KeyEvent)=hardware(event)
        }
    }

}

@Composable internal fun TerminalPanel(model: CloudPcModel,state: PcState) {
    var input by remember { mutableStateOf("") }
    Text(state.terminalConnection)
    Row { TextButton(onClick=model::attachTerminal) { Text("Attach") }; TextButton(onClick=model::detachTerminal) { Text("Detach") } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        LaunchedEffect(maxWidth,state.terminalConnection) { if(state.terminalConnection=="Connected") model.terminal(JSONObject().put("type","resize").put("cols",(maxWidth.value/8).toInt().coerceAtLeast(20)).put("rows",24)) }
        SelectionContainer { Text(state.terminal.ifBlank { "Attach to your persistent PTY session." },fontFamily=FontFamily.Monospace,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.fillMaxWidth().heightIn(min=240.dp,max=420.dp).background(MaterialTheme.colorScheme.surfaceContainer).verticalScroll(rememberScrollState()).padding(12.dp)) }
    }
    OutlinedTextField(input,{input=it},label={Text("Terminal input · paste supported")},modifier=Modifier.fillMaxWidth())
    Row { Button(onClick={model.terminal(JSONObject().put("type","stdin").put("data",input+"\n"));input=""}) { Text("Send") }; TextButton(onClick={model.terminal(JSONObject().put("type","signal").put("signal","SIGINT"))}) { Text("Ctrl-C") } }
}
@Composable private fun AgentPanel(model: CloudPcModel,state: PcState) {
    var cmd by remember { mutableStateOf("") }; var cwd by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while(true) { model.refreshJobs(); delay(2500) } }
    OutlinedTextField(cmd,{cmd=it},label={Text("Command")},modifier=Modifier.fillMaxWidth())
    OutlinedTextField(cwd,{cwd=it},label={Text("Working directory (optional)")},modifier=Modifier.fillMaxWidth())
    Text("Commands run asynchronously with a maximum runtime of 60 minutes.",style=MaterialTheme.typography.bodySmall)
    Button(enabled=cmd.isNotBlank(),onClick={model.submit(cmd,cwd)}) { Text("Run on Cloud PC") }
    var jobId by remember { mutableStateOf("") }
    OutlinedTextField(jobId,{jobId=it},label={Text("Follow job ID")},modifier=Modifier.fillMaxWidth())
    TextButton(enabled=jobId.isNotBlank(),onClick={model.selectJob(jobId)}) { Text("Follow log") }
    SelectionContainer { Text(state.log+"\n"+state.jobs,fontFamily=FontFamily.Monospace) }
}

@Composable internal fun CloudPcConnection(model: CloudPcModel, state: PcState) = CloudPcConnectionInfo(state,model::saveConnection)

@Composable internal fun CloudPcConnectionInfo(state: PcState, save: (String,String)->Unit) {
    var url by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var key by remember { mutableStateOf("") }
    Text("${state.serverUrl.ifBlank { "Server URL missing" }} · ${state.reachability}",modifier=Modifier.testTag("cloudpc-connection"))
    if(state.needsKey || state.serverUrl.isBlank() || state.reachability=="Unreachable") {
        OutlinedTextField(url,{url=it},label={Text("Server URL")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(key,{key=it},label={Text("Access key")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
        TextButton(onClick={save(url,key);key=""}) { Text("Save connection") }
    }
    if(state.actionResult.isNotBlank()) SelectionContainer { Text(state.actionResult,modifier=Modifier.testTag("cloudpc-action-result")) }
}
