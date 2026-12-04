package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected

/** Task-oriented groups are independent of the destinations' persisted data. */
internal enum class WorkArea(val label: String) { WORK("Work"), LIBRARY("Library"), TOOLS("Tools"), YOU("You") }
internal fun workArea(destination: String): WorkArea = when(destination) {
    "Overview", "Chat" -> WorkArea.WORK
    "Projects", "New project", "Library" -> WorkArea.LIBRARY
    "Settings" -> WorkArea.YOU
    else -> WorkArea.TOOLS
}
internal fun workAreaDestination(area: WorkArea): String = when(area) {
    WorkArea.WORK -> "Overview"; WorkArea.LIBRARY -> "Projects"; WorkArea.TOOLS -> "Tools"; WorkArea.YOU -> "Settings"
}

@Composable internal fun WorkNavigation(destination: String, select: (String) -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState()).padding(horizontal=8.dp), horizontalArrangement=Arrangement.SpaceEvenly) {
            WorkArea.entries.forEach { area ->
                val selected=workArea(destination)==area
                TextButton(onClick={select(workAreaDestination(area))},modifier=Modifier.heightIn(min=56.dp).semantics {this.selected=selected}) {
                    Icon(when(area){WorkArea.WORK->Icons.Default.Workspaces;WorkArea.LIBRARY->Icons.Default.FolderOpen;WorkArea.TOOLS->Icons.Default.GridView;WorkArea.YOU->Icons.Default.Person},null,Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp));Text(area.label,fontWeight=if(selected)FontWeight.Bold else FontWeight.Normal,color=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable internal fun WorkLanding(state: AppUiState, navigate:(String)->Unit, resume:()->Unit) {
    val nav=LocalKageNavigation.current
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically) {
            Text("WORK / KAGE",style=MaterialTheme.typography.labelLarge,modifier=Modifier.weight(1f))
            IconButton(onClick=nav.openDrawer) {Icon(Icons.Default.History,"Open history")}
            IconButton(onClick=nav.search) {Icon(Icons.Default.Search,"Search everything")}
        };Text("What’s next?",style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold) }
        item {
            Text("01   IN PROGRESS",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(state.activeProject?.name ?: "Your next workspace",style=MaterialTheme.typography.headlineMedium)
            Text(if(state.isRunning)"Agent working · return to the live turn" else "Continue your conversation and the code beside it.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick=resume,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {Text(if(state.isRunning)"Return to live workspace" else "Enter workspace");Spacer(Modifier.weight(1f));Icon(Icons.Default.ArrowForward,null)}
            Row(Modifier.fillMaxWidth().padding(top=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                Text("${state.changes.size} files to review",style=MaterialTheme.typography.bodySmall)
                Text("${state.queuedFollowUps.size} queued requests",style=MaterialTheme.typography.bodySmall)
            }
        }
        item { HorizontalDivider();Spacer(Modifier.height(20.dp));Text("02   START SOMETHING",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            KageListItem("Open a project","Your code, imports and GitHub repositories",Icons.Default.FolderOpen,onClick={navigate("Projects")})
            KageListItem("Prepare a request","Saved prompts and reusable starters",Icons.Default.Bookmarks,onClick={navigate("Library")}) }
        item { Text("03   WORKSPACE TOOLS",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick={navigate("Agents")},modifier=Modifier.weight(1f).heightIn(min=56.dp)) {Text("Agents & models")}
                OutlinedButton(onClick={navigate("Cloud PC")},modifier=Modifier.weight(1f).heightIn(min=56.dp)) {Text("Cloud PC")}
            }
            TextButton(onClick={navigate("Tools")}) {Text("Explore all tools →")}
        }
    }
}

@Composable internal fun ToolDirectory(navigate:(String)->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Text("TOOLS",style=MaterialTheme.typography.labelLarge);Text("Set up. Connect.\nAutomate.",style=MaterialTheme.typography.displaySmall,fontWeight=FontWeight.Bold);Spacer(Modifier.height(16.dp)) }
        item { Text("COMPUTE & INTELLIGENCE",style=MaterialTheme.typography.labelMedium);KageListItem("Agents","Accounts, models and local installations",Icons.Default.SmartToy,onClick={navigate("Agents")});KageListItem("Cloud PC","Remote machines, desktop and SSH",Icons.Default.DesktopWindows,onClick={navigate("Cloud PC")}) }
        item {HorizontalDivider();Text("CAPTURE & OPERATIONS",style=MaterialTheme.typography.labelMedium);KageListItem("NEX","Notes, tasks, connections and automation",Icons.Default.AutoAwesome,onClick={navigate("NEX")});KageListItem("Activity","Events, checkpoints and artifacts",Icons.Default.History,onClick={navigate("Activity")})}
        item {HorizontalDivider();KageListItem("Readiness & prompt library","Local status and your saved requests",Icons.Default.VerifiedUser,onClick={navigate("Library")});KageListItem("Settings","Device, access, backup and updates",Icons.Default.Settings,onClick={navigate("Settings")})}
    }
}

@Composable internal fun WorkspaceSections(selected:String, changes:Int, android:Boolean, buildEnabled:Boolean=true, select:(String)->Unit) {
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Chat","Files","Changes","Terminal","Preview").let {if(android)it+"Build" else it}.forEach { label ->
                FilterChip(selected==label,onClick={select(label)},enabled=label!="Build" || buildEnabled,label={Text(if(label=="Changes" && changes>0) "Review · $changes" else label)},modifier=Modifier.heightIn(min=48.dp))
            }
        }
        HorizontalDivider()
    }
}

internal fun loadedPathResults(all: List<com.jarves.mh.model.WorkspaceEntry>, visible: List<com.jarves.mh.model.WorkspaceEntry>, query: String): List<com.jarves.mh.model.WorkspaceEntry> {
    val words=query.trim().split(Regex("\\s+")).filter {it.isNotBlank()}
    return if(words.isEmpty()) visible else all.filter {entry -> words.all {entry.path.contains(it,ignoreCase=true)}}
}
internal fun deliveryAction(hasApk:Boolean, stale:Boolean, installedMatches:Boolean):com.jarves.mh.runtime.AndroidAction = when {
    !hasApk -> com.jarves.mh.runtime.AndroidAction.BUILD
    stale -> com.jarves.mh.runtime.AndroidAction.BUILD_AND_RUN
    installedMatches -> com.jarves.mh.runtime.AndroidAction.RUN
    else -> com.jarves.mh.runtime.AndroidAction.INSTALL
}

internal fun reviewPath(paths:List<String>, requested:String?):String? = requested?.takeIf {it in paths} ?: paths.firstOrNull()
