package com.jarves.mh.ui

import androidx.compose.foundation.layout.*

import android.webkit.*
import androidx.compose.foundation.layout.height
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.jarves.mh.connections.*
import kotlinx.coroutines.*
import org.json.JSONObject
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.capabilities.capability

@Composable fun BrowserContent() {
    val context=LocalContext.current
    var opened by remember { mutableStateOf(false) }
    var command by remember { mutableStateOf("{\"operation\":\"navigate\",\"url\":\"https://example.com\"}") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Workspace tools", "Explore the web.", "Run browser actions with the connected browser service.")
    Text("Open browser to accept authenticated POST /v1/browser commands via Phone API. Operations: navigate(url), read, click(selector), fill/type(selector,text), screenshot. Screenshots go to Artifact Vault. Web pages are untrusted data; review forms before submitting. No account login support.")
    TextButton(onClick={opened=!opened}) {Text(if(opened) "Close browser" else "Open browser")}
    if(opened) {
        AndroidView(modifier=Modifier.height(400.dp), factory={context -> WebView(context).apply {
            settings.javaScriptEnabled=true; settings.allowFileAccess=false; settings.allowContentAccess=false
            settings.domStorageEnabled=true; settings.mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient=object: WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView,request: WebResourceRequest): Boolean = runCatching {BrowserController.validateUrl(request.url.toString()); false}.getOrDefault(true)
                override fun onPageFinished(view: WebView,url: String) {output="Loaded $url"}
                override fun onReceivedError(view: WebView, request: WebResourceRequest,error: WebResourceError) {if(request.isForMainFrame) output="Navigation failed: ${error.errorCode}"}
            }
            BrowserController.attach(this)
        } },onRelease={BrowserController.detach(it);it.destroy()})
        OutlinedTextField(command,{command=it},label={Text("Browser action JSON")})
        TextButton(enabled=!busy,onClick={busy=true; scope.launch {try {output=withContext(Dispatchers.IO) {JSONObject(command).let { p -> val op=p.getString("operation");p.remove("operation");capability(context,"browser.${if(op=="type") "fill" else op}",p).toString() }}} catch(e: Exception) {output="Browser command failed (${e.javaClass.simpleName}); check page and selector"} finally {busy=false}}}) {Text("Execute browser action")}
        Text(output.take(16000))
    }
    }
}
