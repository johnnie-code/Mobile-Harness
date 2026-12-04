package com.jarves.mh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jarves.mh.data.HistoryEntry

/** Android adaptation of the reference's route hierarchy, using existing Kage destinations. */
internal data class CommaRoute(val title: String, val destination: String, val icon: ImageVector)
internal val commaRoutes = listOf(
    CommaRoute("Home", "Overview", Icons.Outlined.Home),
    CommaRoute("Inbox", "Inbox", Icons.Outlined.Inbox),
    CommaRoute("Tasks", "Projects", Icons.Outlined.CheckCircleOutline),
    CommaRoute("Drive", "Drive", Icons.Outlined.FolderOpen),
    CommaRoute("Plugins", "NEX", Icons.Outlined.Extension),
)

@Composable
internal fun CommaRouteHeader(title: String, openNavigation: () -> Unit, action: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = openNavigation) { Icon(Icons.Outlined.Menu, "Open navigation") }
        Text(title, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
        action()
    }
}

/** A flat navigation index replaces the previous bottom destinations and history drawer. */
@Composable
internal fun CommaNavigationIndex(destination: String, navigate: (String) -> Unit, search: () -> Unit, create: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("kage", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = create) { Icon(Icons.Outlined.EditNote, "New conversation or project") }
        }
        TextButton(onClick = search, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Search, null); Spacer(Modifier.width(12.dp)); Text("Search") }
        commaRoutes.forEach { route ->
            NavigationDrawerItem(label = { Text(route.title) }, selected = destination == route.destination,
                icon = { Icon(route.icon, null) }, onClick = { navigate(route.destination) }, shape = RoundedCornerShape(8.dp))
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        NavigationDrawerItem(label = { Text("Settings") }, selected = destination == "Settings", icon = { Icon(Icons.Outlined.Settings, null) }, onClick = { navigate("Settings") }, shape = RoundedCornerShape(8.dp))
    }
}

/** Uses actual review/run state. Idle conversations are deliberately not classified as Done. */
internal fun commaCurrentGroup(state: AppUiState): String? = when {
    state.pendingApproval != null || state.changes.isNotEmpty() -> "Needs review"
    state.isRunning || state.projectTerminalRunning || state.androidBuildRunning -> "In progress"
    else -> null
}

@Composable
internal fun CommaHomeBoard(state: AppUiState, entries: List<HistoryEntry>, open: (HistoryEntry) -> Unit,
    resume: () -> Unit, create: () -> Unit, routines: () -> Unit, send: (String) -> Unit, agent: String, pickAgent: () -> Unit) {
    val currentGroup = commaCurrentGroup(state)
    Column(Modifier.fillMaxSize().imePadding()) {
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Tasks", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = create) { Icon(Icons.Outlined.Add, "New task") }
            }
        }
        listOf("Needs review", "In progress", "Loops", "Done").forEach { group ->
            item(key = group) {
                var expanded by rememberSaveable { mutableStateOf(true) }
                val populated = group == currentGroup && state.activeProject != null
                Surface(onClick = { expanded = !expanded }, color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(group, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (populated) "  1" else "  0", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, if (expanded) "Collapse $group" else "Expand $group", Modifier.size(16.dp))
                    }
                }
                if (expanded) {
                    if (populated) CommaTaskCard(entries.firstOrNull { it.chat.id == state.activeChatId }?.title ?: state.activeProject!!.name,
                        state.activeProject!!.name, if (group == "Needs review") "Review changes or approval" else "In progress", resume)
                    else if (group == "Loops") TextButton(onClick = routines) { Text("Scheduled jobs & recipes") }
                    else Text(when (group) { "Done" -> "Completed tasks will appear here when completion is recorded."; "Needs review" -> "Nothing needs your review."; else -> "No task is running." },
                        Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (entries.isNotEmpty()) {
            item { Text("Recent conversations", Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            items(entries.take(8), key = { it.project.id + it.chat.id }) { entry -> CommaTaskCard(entry.title, entry.project.name, "", { open(entry) }) }
        }
        item { OutlinedButton(onClick = create, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Start a conversation") } }
    }
    var prompt by rememberSaveable { mutableStateOf("") }
    Surface(Modifier.fillMaxWidth().padding(16.dp),shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
        Column {
            androidx.compose.foundation.text.BasicTextField(prompt,{prompt=it},
                modifier=Modifier.fillMaxWidth().padding(16.dp).heightIn(min=56.dp,max=160.dp),
                textStyle=MaterialTheme.typography.bodyLarge.copy(color=MaterialTheme.colorScheme.onSurface),
                decorationBox={field -> Box { if(prompt.isEmpty()) Text("What would you like to do?",style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant);field() }})
            Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=create) {Icon(Icons.Outlined.Add,"New conversation or project")}
                TextButton(onClick=pickAgent,modifier=Modifier.weight(1f)) {Text(agent,style=MaterialTheme.typography.bodySmall);Icon(Icons.Outlined.ExpandMore,null,Modifier.size(16.dp))}
                IconButton(onClick={val text=prompt;prompt="";send(text)},enabled=prompt.isNotBlank()&&!state.isRunning&&!state.projectTerminalRunning&&!state.androidBuildRunning) {Icon(Icons.Outlined.ArrowUpward,"Send new task")}
            }
        }
    }
    }

}

@Composable
internal fun CommaTaskCard(title: String, workspace: String, status: String, open: () -> Unit) {
    Surface(onClick = open, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.padding(top = 2.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.bodyMedium)
            }
            if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(workspace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
