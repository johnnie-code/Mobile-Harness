package com.jarves.mh.ui

import androidx.compose.foundation.layout.*

import android.app.Application
import androidx.compose.material3.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.connections.*
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.pocketforge.*
import kotlinx.coroutines.*

@Composable fun SearchContent() {
    val context=LocalContext.current
    val model=remember { PhoneProjectHost.get(context.applicationContext as Application) }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var project by remember { mutableStateOf("") }
    var documents by remember { mutableStateOf(emptyList<SearchDocument>()) }
    var selected by remember { mutableStateOf<SearchDocument?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Search", "Find the thread.", "Search the work saved on this phone, then open the details.")
    Text("Search persisted native chats, projects, tasks, commands, activity, artifacts, messages, skills, memories, scheduled jobs and orchestration. Remote PocketForge native sessions are not downloaded/indexed.")
    OutlinedTextField(query,{query=it},label={Text("Search words")})
    OutlinedTextField(type,{type=it},label={Text("Type filter; blank = all")})
    OutlinedTextField(project,{project=it},label={Text("Project ID filter; blank = all")})
    TextButton(enabled=!busy && query.isNotBlank(),onClick={busy=true;scope.launch { try {
        documents=withContext(Dispatchers.IO) {
            val p=org.json.JSONObject().put("query",query)
            if(project.isNotBlank()) p.put("projectId",project)
            val result=com.jarves.mh.capabilities.capability(context,"search.universal",p) as org.json.JSONArray
            (0 until result.length()).map { i -> val row=result.getJSONObject(i); SearchDocument(row.getString("id"),row.getString("type"),row.optString("project"),row.getString("title"),row.getString("text"),row.optString("target")) }
        };message="Found ${documents.size} matching local records"
    } catch(e: Exception) {message=e.message ?: "Search failed"} finally {busy=false} }}) {Text("Search local work")}

    Text(message)
    SessionSearch.find(documents,query,type,project).forEach { doc ->
        TextButton(onClick={selected=doc}) {Text("${doc.type}: ${doc.title} · ${doc.text.take(100)}")}
    }
    selected?.let { doc -> AlertDialog(onDismissRequest={selected=null},title={Text(doc.title)},text={Text(doc.text.take(12000),Modifier.verticalScroll(rememberScrollState()))},confirmButton={TextButton(onClick={selected=null}) {Text("Close")}},dismissButton={
        if(doc.project.isNotBlank()) TextButton(onClick={
            val p=model.state.value.projects.find {it.id==doc.project}
            if(p!=null) {model.openProject(p); if(doc.type=="chats") model.switchChat(doc.target); message="Opened project/chat; return to the project tab"} else message="Project no longer registered"
            selected=null
        }) {Text("Open project / chat")}
    }) }
    }
}
