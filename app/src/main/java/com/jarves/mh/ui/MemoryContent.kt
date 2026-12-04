package com.jarves.mh.ui

import androidx.compose.foundation.layout.*

import androidx.compose.ui.Modifier

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import com.jarves.mh.pocketforge.PhoneProjectHost
import android.app.Application
import com.jarves.mh.capabilities.capability
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable fun MemoryContent() {
    val context=LocalContext.current
    val model=remember { PhoneProjectHost.get(context.applicationContext as Application) }
    val native by model.state.collectAsState()
    val scope=rememberCoroutineScope()
    val records=remember { WorkspaceRecords.at(context.filesDir) }
    val memory=remember { ProjectMemory(records) }
    val project=native.activeProject?.id
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("lessons") }
    var revision by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Context", "Keep the useful details.", "Save project knowledge for future agent turns.")
    Text("Project: ${native.activeProject?.name ?: "Open a native project first"}. Memories are injected into new native-agent requests; existing sessions keep their previous context. Do not store secrets here.")
    if(project!=null) {
        ProjectMemory.categories.forEach { c -> TextButton(onClick={category=c}) { Text(if(category==c) "[$c]" else c) } }
        OutlinedTextField(text,{text=it},label={Text("New $category memory")})
        TextButton(enabled=text.isNotBlank(),onClick={scope.launch { message=runCatching {capability(context,"memory.write",JSONObject().put("projectId",project).put("category",category).put("text",text)); revision++; text=""; "Memory saved"}.getOrElse {it.message ?: "Could not save memory"} }}) {Text("Save memory")}
        OutlinedTextField(query,{query=it},label={Text("Search this project's memory")})
        remember(project,query,revision) { memory.search(project,query) }.takeLast(30).forEach { row ->
            Text("${row.optString("category")}: ${row.optString("text")}")
            TextButton(onClick={scope.launch { message=runCatching {capability(context,"memory.delete",JSONObject().put("projectId",project).put("id",row.getString("id"))); revision++; "Memory deleted"}.getOrElse {it.message ?: "Delete failed"} }}) {Text("Delete memory")}
        }
        Text(message)
    }
    }
}
