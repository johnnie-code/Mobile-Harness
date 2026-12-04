package com.jarves.mh.nex

import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarves.mh.R
import com.jarves.mh.capabilities.AppCapabilities
import kotlinx.coroutines.*
import org.json.JSONObject

class NexCaptureActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            com.jarves.mh.ui.theme.PocketTheme {
                var text by remember { mutableStateOf("") }; var error by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
                val scope=rememberCoroutineScope()
                Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Capture to NEX",style=MaterialTheme.typography.headlineMedium)
                    OutlinedTextField(text,{text=it},label={Text("A thought, note or task")},modifier=Modifier.fillMaxWidth(),minLines=3)
                    if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
                    Button(enabled=text.isNotBlank() && !busy,onClick={busy=true;scope.launch {
                        val result=withContext(Dispatchers.IO) { AppCapabilities.get(application).invoke("nex.inbox.save",JSONObject().put("data",JSONObject().put("title",text))) }
                        busy=false
                        if(result.optBoolean("ok")) finish() else error=result.getJSONObject("error").getString("message")
                    }}) {Text("Send to inbox")}
                    TextButton(onClick={finish()}) {Text("Close")}
                } }
            }
        }
    }
}
class NexCaptureWidget: AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending=PendingIntent.getActivity(context,711,Intent(context,NexCaptureActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ids.forEach { id -> manager.updateAppWidget(id,RemoteViews(context.packageName,R.layout.nex_capture_widget).apply { setOnClickPendingIntent(R.id.nex_capture,pending) }) }
    }
}
