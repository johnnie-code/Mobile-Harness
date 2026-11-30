package com.jarves.mh.ui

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
    Text("Universal local search",style=MaterialTheme.typography.titleMedium)
    Text("Search persisted native chats, projects, tasks, commands, activity, artifacts, messages, skills, memories, scheduled jobs and orchestration. Remote PocketForge native sessions are not downloaded/indexed.")
    OutlinedTextField(query,{query=it},label={Text("Search words")})
    OutlinedTextField(type,{type=it},label={Text("Type filter; blank = all")})
    OutlinedTextField(project,{project=it},label={Text("Project ID filter; blank = all")})
    TextButton(enabled=!busy,onClick={busy=true;scope.launch { try { documents=withContext(Dispatchers.IO) {
        val docs=mutableListOf<SearchDocument>(); val prefs=AppPreferences(context)
        prefs.loadProjects().forEach { p ->
            docs+=SearchDocument(p.id,"projects",p.id,p.name,p.description)
            prefs.loadProjectChats(p.id).forEach { chat -> prefs.loadMessages(p.id,chat.id).forEach { m -> docs+=SearchDocument(m.id,"chats",p.id,chat.title,m.text,chat.id) } }
        }
        val ledger=DeviceLedger.at(context.filesDir)
        listOf("tasks","activity","artifacts").forEach { key -> ledger.rows(key).forEachIndexed { i,row -> docs+=SearchDocument(row.optString("id",row.optString("key",i.toString())),key,row.optString("project"),row.optString("name",row.optString("operation")),row.toString(),row.optString("id")) } }
        val records=WorkspaceRecords.at(context.filesDir)
        listOf("memory","messages","skills","jobs","job-history","deliveries","orchestration").forEach { key -> records.rows(key).forEach { row -> docs+=SearchDocument(row.getString("id"),key,row.optString("project"),row.optString("title",key),row.toString()) } }
        docs
    };message="Indexed ${documents.size} local records" } catch(e: Exception) {message="Indexing failed (${e.javaClass.simpleName})"} finally {busy=false} }}) {Text("Refresh index")}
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
