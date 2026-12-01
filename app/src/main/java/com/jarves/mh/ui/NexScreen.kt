package com.jarves.mh.ui

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.jarves.mh.capabilities.AppCapabilities
import com.jarves.mh.nex.NexStore
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

@Composable fun NexScreen() {
    val app=LocalContext.current.applicationContext as Application
    val registry=remember { AppCapabilities.get(app) }
    val scope=rememberCoroutineScope()
    var section by remember { mutableStateOf("inbox") }
    var inboxCount by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var capture by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var collections by remember { mutableStateOf<Map<String,List<JSONObject>>>(emptyMap()) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var deleting by remember { mutableStateOf<JSONObject?>(null) }
    var filter by remember { mutableStateOf("all") }
    var sort by remember { mutableStateOf("updated") }
    var busy by remember { mutableStateOf(false) }
    suspend fun refresh() {
        val output=withContext(Dispatchers.IO) { registry.invoke("nex.search",JSONObject().apply { if(query.isNotBlank()) put("query",query) }) }
        val inbox=withContext(Dispatchers.IO) { registry.invoke("nex.inbox.list",JSONObject()) }
        if(inbox.optBoolean("ok")) inboxCount=inbox.getJSONArray("result").length()
        if(output.optBoolean("ok")) {
            val result=output.getJSONObject("result")
            collections=NexStore.kinds.associateWith { key -> val a=result.getJSONArray(key); (0 until a.length()).map { a.getJSONObject(it) } }
        } else error=output.getJSONObject("error").getString("message")
    }
    fun call(name: String, params: JSONObject, after: ()->Unit = {}) {
        busy=true; scope.launch { try {
            val output=withContext(Dispatchers.IO) { registry.invoke(name,params) }
            if(output.optBoolean("ok")) { error=""; after(); refresh() } else error=output.getJSONObject("error").getString("message")
        } finally { busy=false } }
    }
    LaunchedEffect(query) { while(isActive) { refresh(); delay(2000) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("NEX",style=MaterialTheme.typography.headlineMedium)
        Text("A little space for what’s next.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            NexStore.kinds.forEach { key -> FilterChip(section==key,{section=key;filter="all"},label={Text(key.replaceFirstChar { it.uppercase() } + if(key=="inbox") " $inboxCount" else "")}) }
            FilterChip(section=="agents",{section="agents"},label={Text("Agents")})
        }
        if(section=="agents") {
            Text("Existing app harnesses",style=MaterialTheme.typography.titleMedium)
            com.jarves.mh.model.AgentKind.entries.forEach {Text(it.title)}
            Text("Cloud PC terminal agents",style=MaterialTheme.typography.titleMedium)
            com.jarves.mh.cloudpc.CloudCliEntries()
            return@Column
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
        if(section=="inbox") {
            OutlinedTextField(capture,{capture=it},label={Text("Capture a thought")},modifier=Modifier.fillMaxWidth())
            Button(enabled=capture.isNotBlank() && !busy,onClick={call("nex.inbox.save",JSONObject().put("data",JSONObject().put("title",capture))) { capture="" }}) {Text("Send to inbox")}
        } else Button(enabled=!busy,onClick={editing=JSONObject().put("title","")}) { Text("New ${section.removeSuffix("s")}") }
        OutlinedTextField(query,{query=it},label={Text("Search NEX")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        if(section!="inbox") {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                (if(section=="tasks") listOf("all")+NexStore.taskStatuses else if(section=="notes") listOf("all","pinned")+(collections[section].orEmpty().map { it.optString("folder") }.filter { it.isNotBlank() }.distinct()) else listOf("all","active","archived")).forEach { f -> FilterChip(filter==f,{filter=f},label={Text(f)}) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                (if(section=="tasks") listOf("updated","priority","due") else listOf("updated","title")).forEach { s -> FilterChip(sort==s,{sort=s},label={Text("Sort: $s")}) }
            }
        }
        val rows=collections[section].orEmpty().filter { row -> when {
            filter=="all" -> true
            section=="tasks" -> row.optString("status","todo")==filter
            section=="notes" -> if(filter=="pinned") row.optBoolean("pinned") else row.optString("folder")==filter
            else -> if(filter=="archived") row.optBoolean("archived") else !row.optBoolean("archived")
        } }.sortedWith(compareByDescending<JSONObject> { it.optBoolean("pinned") }.thenBy {
            when(sort) { "priority" -> it.optInt("priority",2).toLong(); "due" -> it.optLong("dueAt").takeIf { d -> d>0 } ?: Long.MAX_VALUE; else -> -it.optLong("updatedAt") }
        }.thenBy { it.optString("title") }).let { if(sort=="title") it.sortedBy { row -> row.optString("title").lowercase() } else it }
        if(rows.isEmpty()) Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow) {
            Text(if(query.isBlank()) "Nothing here yet. Capture a thought and make room for your next idea." else "No matches. Try another search.",Modifier.fillMaxWidth().padding(24.dp))
        }
        rows.forEach { row ->
            Card(onClick={editing=JSONObject(row.toString())},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text((if(row.optBoolean("pinned")) "↑ " else "")+row.getString("title"),style=MaterialTheme.typography.titleMedium)
                    if(row.optString("body").isNotBlank()) Text(row.getString("body").take(180),style=MaterialTheme.typography.bodyMedium,maxLines=3)
                    if(section=="tasks") {
                        Text("P${row.optInt("priority",2)} · ${row.optString("status","todo")}",style=MaterialTheme.typography.labelMedium)
                        val due=row.optLong("dueAt")
                        if(due>0) Text("Due ${DateFormat.getDateInstance().format(Date(due))}",color=if(java.time.Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).toLocalDate().isBefore(LocalDate.now()) && row.optString("status")!="done") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if(section=="projects") { Text("${row.optString("status","idea")} · ${row.optInt("progress")}%"+if(row.optBoolean("archived")) " · archived" else ""); LinearProgressIndicator(progress={row.optInt("progress")/100f},modifier=Modifier.fillMaxWidth()) }
                    val linked=collections["projects"].orEmpty().find { it.getString("id")==row.optString("projectId") }
                    if(linked!=null) Text("Project: ${linked.getString("title")}",style=MaterialTheme.typography.labelMedium)
                    Text("Updated ${DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(row.optLong("updatedAt")))}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(section=="inbox") Row(Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("notes","projects","tasks").forEach { target -> TextButton(enabled=!busy,onClick={call("nex.inbox.convert",JSONObject().put("id",row.getString("id")).put("target",target))}) {Text("To $target")} }
                }
            }
        }
    }
    }
    editing?.let { row -> NexEditor(section,row,collections,busy,
        onDismiss={editing=null},onSave={data -> call("nex.$section.save",JSONObject().put("data",data)) { editing=null }},
        onDelete={deleting=row},onPromote={call("nex.projects.promote",JSONObject().put("id",row.getString("id"))) { editing=null }}) }
    deleting?.let { row -> AlertDialog(onDismissRequest={deleting=null},title={Text("Delete this item?")},text={Text(row.getString("title"))},confirmButton={TextButton(enabled=!busy,onClick={call("nex.$section.delete",JSONObject().put("id",row.getString("id"))) { deleting=null;editing=null }}) {Text("Delete")}},dismissButton={TextButton(onClick={deleting=null}) {Text("Keep")}}) }
}

@Composable private fun NexEditor(kind: String, row: JSONObject, collections: Map<String,List<JSONObject>>, busy: Boolean, onDismiss: ()->Unit, onSave: (JSONObject)->Unit, onDelete: ()->Unit, onPromote: ()->Unit) {
    var title by remember { mutableStateOf(row.optString("title")) }; var bodyValue by remember { mutableStateOf(TextFieldValue(row.optString("body"))) }
    val body=bodyValue.text
    fun format(label: String, syntax: String) {
        val start=bodyValue.selection.min; val end=bodyValue.selection.max
        val selected=body.substring(start,end)
        val insertion=when(label) { "B" -> "**${selected.ifBlank { "bold" }}**"; "I" -> "*${selected.ifBlank { "italic" }}*"; else -> if(selected.isBlank()) syntax else when(label) { "H" -> "\n## $selected"; "List" -> "\n- $selected"; "Code" -> "\n```\n$selected\n```"; "Quote" -> "\n> $selected"; else -> "\n- [ ] $selected" } }
        bodyValue=TextFieldValue(body.replaceRange(start,end,insertion),TextRange(start+insertion.length))
    }
    var folder by remember { mutableStateOf(row.optString("folder")) }; var pinned by remember { mutableStateOf(row.optBoolean("pinned")) }
    var status by remember { mutableStateOf(row.optString("status",if(kind=="tasks") "todo" else "idea")) }
    var priority by remember { mutableIntStateOf(row.optInt("priority",2)) }; var archived by remember { mutableStateOf(row.optBoolean("archived")) }
    var progress by remember { mutableStateOf(row.optInt("progress").toString()) }
    var project by remember { mutableStateOf(row.optString("projectId")) }; var plan by remember { mutableStateOf(row.optString("plan")) }; var milestones by remember { mutableStateOf(row.optString("milestones")) }
    var noteIds by remember { mutableStateOf(row.optJSONArray("noteIds")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()) }
    var due by remember { mutableStateOf(row.optLong("dueAt").takeIf { it>0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() } ?: "") }
    var preview by remember { mutableStateOf(false) }
    val dueMillis=if(due.isBlank()) 0L else runCatching { LocalDate.parse(due).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(row.has("id")) "Edit ${kind.removeSuffix("s")}" else "New ${kind.removeSuffix("s")}")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title,{title=it},label={Text("Title")})
            if(kind=="notes") {
                Row(Modifier.horizontalScroll(rememberScrollState())) { listOf("B" to "**bold**", "I" to "*italic*", "H" to "\n## Heading", "List" to "\n- Item", "Code" to "\n```\ncode\n```", "Quote" to "\n> Quote", "Check" to "\n- [ ] Task").forEach { (label,syntax) -> TextButton(onClick={format(label,syntax)}) {Text(label)} } }
                TextButton(onClick={preview=!preview}) {Text(if(preview) "Edit Markdown" else "Preview rich text")}
            }
            if(preview) NexNotePreview(body) { bodyValue=TextFieldValue(it,TextRange(it.length)) } else OutlinedTextField(bodyValue,{bodyValue=it},label={Text(if(kind=="notes") "Rich text (Markdown)" else "Notes")},minLines=4)
            if(kind=="notes") {
                OutlinedTextField(folder,{folder=it},label={Text("Folder")})
                Row { Checkbox(pinned,{pinned=it});Text("Pinned",Modifier.padding(top=12.dp)) }
            }
            if(kind=="tasks" || kind=="projects") Row(Modifier.horizontalScroll(rememberScrollState())) { (if(kind=="tasks") NexStore.taskStatuses else NexStore.projectStatuses).forEach { s -> FilterChip(status==s,{status=s},label={Text(s)}) } }
            if(kind=="tasks") {
                Row { (0..3).forEach { p -> FilterChip(priority==p,{priority=p},label={Text("P$p")}) } }
                OutlinedTextField(due,{due=it},label={Text("Due date YYYY-MM-DD (optional)")},isError=dueMillis==null)
            }
            if(kind=="tasks" || kind=="notes") {
                Text("Linked project")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    FilterChip(project.isBlank(),{project=""},label={Text("None")})
                    collections["projects"].orEmpty().forEach { p -> FilterChip(project==p.getString("id"),{project=p.getString("id")},label={Text(p.getString("title"))}) }
                }
            }
            if(kind=="projects") {
                OutlinedTextField(progress,{progress=it},label={Text("Progress 0–100")},isError=progress.toIntOrNull() !in 0..100)
                OutlinedTextField(plan,{plan=it},label={Text("Plan sections (Markdown)")},minLines=3)
                OutlinedTextField(milestones,{milestones=it},label={Text("Milestones / checklist")},minLines=3)
                Text("Linked notes")
                collections["notes"].orEmpty().forEach { note -> Row { Checkbox(note.getString("id") in noteIds,{checked -> noteIds=if(checked) noteIds+note.getString("id") else noteIds-note.getString("id")});Text(note.getString("title"),Modifier.padding(top=12.dp)) } }
                collections["tasks"].orEmpty().filter { it.optString("projectId")==row.optString("id") && row.has("id") }.forEach { Text("${it.optString("status","todo")}: ${it.getString("title")}") }
                Row { Checkbox(archived,{archived=it});Text("Archived",Modifier.padding(top=12.dp)) }
                if(row.has("id")) { if(row.optString("codeProjectId").isBlank()) TextButton(enabled=!busy,onClick=onPromote) {Text("Promote to code project")} else Text("Code project: ${row.getString("codeProjectId")}") }
            }
            if(row.has("id")) {
                Text("Created ${DateFormat.getDateTimeInstance().format(Date(row.optLong("createdAt")))}",style=MaterialTheme.typography.bodySmall)
                TextButton(enabled=!busy,onClick=onDelete) {Text("Delete",color=MaterialTheme.colorScheme.error)}
            }
        }
    },confirmButton={TextButton(enabled=!busy && title.isNotBlank() && dueMillis!=null && (kind!="projects" || progress.toIntOrNull() in 0..100),onClick={
        val data=JSONObject().put("title",title).put("body",body)
        if(row.has("id")) data.put("id",row.getString("id"))
        when(kind) {
            "notes" -> data.put("folder",folder).put("pinned",pinned).put("projectId",project)
            "tasks" -> data.put("status",status).put("priority",priority).put("dueAt",dueMillis).put("projectId",project)
            "projects" -> data.put("status",status).put("progress",progress.toInt()).put("archived",archived).put("plan",plan).put("milestones",milestones).put("noteIds",JSONArray(noteIds.toList()))
        }; onSave(data)
    }) {Text("Save")}},dismissButton={TextButton(onClick=onDismiss) {Text("Cancel")}})
}


/** Render editable checklists without interpreting checklist-looking text inside fenced code. */
@Composable private fun NexNotePreview(body: String, onChange: (String)->Unit) {
    val lines=body.lines()
    val chunks=remember(body) {
        val out=mutableListOf<Pair<Int,String>>();val pending=mutableListOf<String>();var code=false
        fun flush() { if(pending.isNotEmpty()) { out+=-1 to pending.joinToString("\n");pending.clear() } }
        lines.forEachIndexed { index,line ->
            if(line.trimStart().startsWith("```")) code=!code
            if(!code && Regex("^\\s*[-*] \\[[ xX]\\] .*").matches(line)) { flush();out+=index to line } else pending+=line
        };flush();out
    }
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
        chunks.forEach { (index,text) -> if(index<0) MarkdownText(text) else Row {
            Checkbox(checked=Regex("^\\s*[-*] \\[[xX]\\]").containsMatchIn(text),onCheckedChange={checked ->
                val changed=lines.toMutableList();changed[index]=text.replaceFirst(Regex("\\[[ xX]\\]"),if(checked) "[x]" else "[ ]");onChange(changed.joinToString("\n"))
            })
            Box(Modifier.weight(1f).padding(top=12.dp)) { MarkdownText(text.substringAfter("] ")) }
        } }
    }
}
