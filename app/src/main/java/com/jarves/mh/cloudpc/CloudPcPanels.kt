package com.jarves.mh.cloudpc

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable fun FilesPanel(model: CloudPcModel) {
    val context=LocalContext.current
    var path by rememberSaveable { mutableStateOf(".") }
    var target by rememberSaveable { mutableStateOf("") }
    var listing by remember { mutableStateOf<JSONObject?>(null) }
    var content by remember { mutableStateOf("") }
    var loadedPath by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf("") }
    suspend fun operation(op: String,args: JSONObject=JSONObject().put("path",path)): JSONObject = JSONObject(model.result(CloudPcTools.command(op,args)))
    val download=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if(uri!=null) model.run {
        val bytes=Base64.decode(operation("read").getString("data"),Base64.DEFAULT)
        withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(bytes) } }; message="Downloaded ${bytes.size} bytes"
    } }
    val upload=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) model.run {
        val bytes=withContext(Dispatchers.IO) { requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val out=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
            while(true) { val n=input.read(buffer); if(n<0) break; check(out.size()+n<=CloudPcTools.LIMIT) { "Upload exceeds 512 KiB" }; out.write(buffer,0,n) }; out.toByteArray()
        } }
        model.upload(path,bytes); message="Uploaded ${bytes.size} bytes"
    } }
    com.jarves.mh.ui.WorkbenchHeading("Cloud PC", "Remote files", "Browse, transfer and edit the files on your machine.")
    Text("Transfers and text edits: 512 KiB maximum. Directories: 500 entries. Secret paths protected.",style=MaterialTheme.typography.bodySmall)
    OutlinedTextField(path,{path=it},label={Text("Remote path")},modifier=Modifier.fillMaxWidth())
    com.jarves.mh.ui.WorkbenchActions {
        TextButton(onClick={model.run { listing=operation("list"); path=listing!!.getString("path") }}) { Text("Browse") }
        TextButton(onClick={model.run {
            val bytes=Base64.decode(operation("read").getString("data"),Base64.DEFAULT)
            val decoder=Charsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            content=decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString(); loadedPath=path; message="Opened $path"
        }}) { Text("Open text") }
    }
    listing?.optJSONArray("entries")?.let { entries -> for(i in 0 until entries.length()) {
        val row=entries.getJSONObject(i)
        TextButton(onClick={path=listing!!.getString("path").trimEnd('/')+"/"+row.getString("name")}) { Text("${if(row.getBoolean("directory")) "▸" else "·"} ${row.getString("name")} · ${row.getLong("size")} B") }
    } }
    com.jarves.mh.ui.WorkbenchActions { TextButton(onClick={upload.launch(arrayOf("*/*"))}) { Text("Upload here") }; TextButton(onClick={download.launch(path.substringAfterLast('/').ifBlank { "download" })}) { Text("Download") } }
    if(loadedPath.isNotBlank()) {
        Text("Editing $loadedPath")
        OutlinedTextField(content,{ if(it.toByteArray().size<=CloudPcTools.LIMIT) content=it },modifier=Modifier.fillMaxWidth().heightIn(min=180.dp,max=400.dp),textStyle=LocalTextStyle.current.copy(fontFamily=FontFamily.Monospace))
        Button(onClick={pending="save"}) { Text("Save changes") }
    }
    OutlinedTextField(target,{target=it},label={Text("Rename destination")},modifier=Modifier.fillMaxWidth())
    com.jarves.mh.ui.WorkbenchActions { TextButton(enabled=target.isNotBlank(),onClick={pending="rename"}) { Text("Rename") }; TextButton(onClick={pending="delete"}) { Text("Delete") } }
    Text(message)
    if(pending.isNotBlank()) AlertDialog(onDismissRequest={pending=""},title={Text("Confirm $pending")},text={Text(if(pending=="save") "Overwrite $loadedPath?" else "$pending $path${if(pending=="rename") " to $target" else ""}?")},confirmButton={TextButton(onClick={val op=pending; pending=""; model.run {
        when(op) {
            "save" -> model.upload(loadedPath,content.toByteArray())
            "rename" -> operation("rename",JSONObject().put("path",path).put("target",target))
            else -> operation("delete")
        }; message="$op succeeded"
    }}) { Text("Confirm") }},dismissButton={TextButton(onClick={pending=""}) { Text("Cancel") }})
}

@Composable fun MonitorPanel(model: CloudPcModel) {
    var snapshot by remember { mutableStateOf<JSONObject?>(null) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while(true) {
        try { snapshot=JSONObject(model.result(CloudPcTools.command("monitor"))); error="" }
        catch(e: kotlinx.coroutines.CancellationException) { throw e }
        catch(e: Exception) { error=e.message.orEmpty() }
        delay(5000)
    } }
    com.jarves.mh.ui.WorkbenchHeading("Cloud PC", "Machine health", "Live resource use and processes, reported by your machine.")
    Text("Live snapshots · every 5 seconds after completion · no estimated values")
    if(error.isNotBlank()) Text("Snapshot stale: $error",color=MaterialTheme.colorScheme.error)
    snapshot?.let { s ->
        com.jarves.mh.ui.KageCard {
            Text("CPU · ${s.getDouble("cpu_percent")}%",style=MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress={ (s.getDouble("cpu_percent")/100.0).toFloat().coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
            Text("RAM · ${s.getLong("ram_used")/1048576} / ${s.getLong("ram_total")/1048576} MiB")
            Text("Disk · ${s.getLong("disk_used")/1048576} / ${s.getLong("disk_total")/1048576} MiB")
        }
        val processes=s.getJSONArray("processes")
        for(i in 0 until processes.length()) { val p=processes.getJSONObject(i)
            Row(Modifier.fillMaxWidth()) {
                Text("${p.getInt("pid")} ${p.getString("name")} · ${p.getLong("rss")/1024} KiB",modifier=Modifier.weight(1f))
                if(p.getBoolean("owned")) TextButton(onClick={selected=p}) { Text("Stop") }
            }
        }
    } ?: Text("Waiting for real monitoring data…")
    selected?.let { p -> AlertDialog(onDismissRequest={selected=null},title={Text("Stop ${p.getString("name")}?")},text={Text("Send SIGTERM to your process ${p.getInt("pid")}. Unsaved work may be lost.")},confirmButton={TextButton(onClick={selected=null; model.run { model.result(CloudPcTools.command("kill",p)) }}) { Text("Stop process") }},dismissButton={TextButton(onClick={selected=null}) { Text("Cancel") }}) }
}
