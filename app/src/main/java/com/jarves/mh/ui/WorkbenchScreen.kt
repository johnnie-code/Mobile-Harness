package com.jarves.mh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarves.mh.model.Project
import com.jarves.mh.workbench.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Reusable hierarchy for setup, tools and workspaces; grows with the user's text size. */
@Composable
fun WorkbenchHeading(eyebrow: String, title: String, description: String, icon: ImageVector = Icons.Default.AutoAwesome) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .09f), MaterialTheme.colorScheme.surfaceContainerLow))).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WorkbenchScreen(state: AppUiState, open: (Project) -> Unit, navigate: (String) -> Unit, resume: () -> Unit) {
    val context = LocalContext.current
    val store = remember { WorkbenchStore(File(context.filesDir, "workbench/presentation.json")) }
    var data by remember { mutableStateOf(WorkbenchData()) }
    var error by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf("Projects") }
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(ProjectOrder.RECENT) }
    var editing by remember { mutableStateOf<SavedPrompt?>(null) }
    var remove by remember { mutableStateOf<SavedPrompt?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { store.load() } }.onSuccess { data = it; loaded = true }
            .onFailure { error = "Couldn’t read your favorites and prompts. The saved file has been retained. Your projects are unaffected." }
    }
    fun save(next: WorkbenchData, after: () -> Unit = {}) {
        if (!loaded || busy) return
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { store.save(next) } }.onSuccess { data = next; error = ""; after() }
                .onFailure { error = "Couldn’t save. Your previous favorites and prompts are retained. Check free storage and try again." }
            busy = false
        }
    }
    val projects = remember(state.projects, query, favoritesOnly, order, data.favorites) {
        selectProjects(state.projects, query, data.favorites, favoritesOnly, order)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = LocalKageNavigation.current.openDrawer) { Icon(Icons.Default.Menu, "Open navigation and history") }
                Text("kage", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { navigate("Settings") }) { Icon(Icons.Default.Settings, "Settings") }
            }
            WorkbenchHeading("Your workbench", "Make room for your next idea.", "Pick up a project, prepare a prompt, or connect your tools.")
        }
        item {
            KageCard {
                Text(if (state.isRunning) "Agent is working" else "Continue where you left off", style = MaterialTheme.typography.titleMedium)
                Text(state.activeProject?.name ?: "Open a project to start a conversation.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = resume, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Icon(Icons.Default.ChatBubbleOutline, null); Spacer(Modifier.width(8.dp)); Text(if (state.isRunning) "View active conversation" else "Open chat") }
                Text("${state.changes.size} changed files · ${state.queuedFollowUps.size} queued follow-ups", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            WorkbenchSectionTabs(listOf("Projects", "Prompt library", "Readiness"), section) { section = it }
        }
        if (error.isNotBlank()) item { Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) { Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer) } }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        when (section) {
            "Projects" -> {
                item {
                    OutlinedTextField(query, { query = it }, label = { Text("Find a project") }, leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear project search") } })
                    WorkbenchSectionTabs(listOf("All projects", "Favorites"), if (favoritesOnly) "Favorites" else "All projects") { favoritesOnly = it == "Favorites" }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${projects.size} projects", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { order = if (order == ProjectOrder.RECENT) ProjectOrder.NAME else ProjectOrder.RECENT }) { Text(if (order == ProjectOrder.RECENT) "Recent first" else "Name A–Z") }
                    }
                }
                items(projects, key = { it.id }) { project ->
                    KageCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(project.name, style = MaterialTheme.typography.titleMedium); Text(project.language, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            IconButton(enabled = loaded && !busy, onClick = { save(data.copy(favorites = if (project.id in data.favorites) data.favorites - project.id else data.favorites + project.id)) }) {
                                Icon(if (project.id in data.favorites) Icons.Default.Star else Icons.Default.StarBorder, if (project.id in data.favorites) "Remove ${project.name} from favorites" else "Favorite ${project.name}", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (project.description.isNotBlank()) Text(project.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { open(project) }, enabled = !state.isRunning || state.activeProject?.id == project.id, modifier = Modifier.fillMaxWidth()) { Text("Open project") }
                    }
                }
                if (projects.isEmpty()) item { KageEmptyState("A little space to build", if (favoritesOnly) "Tap a star in All projects to keep a project close." else if (query.isNotBlank()) "Try a project name, language, or description." else "Create a workspace or import your existing code.", Icons.Default.FolderOpen) }
                item { OutlinedButton(onClick = { navigate("Projects") }, modifier = Modifier.fillMaxWidth()) { Text("Create, import & manage projects") } }
            }
            "Prompt library" -> {
                item {
                    Text("Good starts, saved", style = MaterialTheme.typography.titleLarge)
                    Text("Copy a starter, adapt it in chat, then send when you’re ready. Prompts never execute from here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { editing = SavedPrompt(title = "", body = "") }, enabled = loaded && !busy && data.prompts.size < 100, modifier = Modifier.fillMaxWidth()) { Text("Save a new prompt") }
                }

                items(data.prompts + promptStarters, key = { it.id }) { prompt ->
                    KageCard {
                        Text(prompt.title, style = MaterialTheme.typography.titleMedium)
                        Text(prompt.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        WorkbenchActions {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(prompt.body)) }) { Text("Copy prompt") }
                            if (prompt in data.prompts) {
                                TextButton(onClick = { editing = prompt }, enabled = !busy) { Text("Edit") }
                                TextButton(onClick = { remove = prompt }, enabled = !busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
            else -> {
                item { WorkbenchHeading("Readiness", "Know your workspace", "These are local status indicators. Opening an agent or connection lets you verify its live service.", Icons.Default.VerifiedUser) }
                item { KageCard {
                    KageListItem("Runtime", state.startupStage.name.lowercase().replaceFirstChar(Char::uppercase), Icons.Default.Terminal, onClick = { navigate("Settings") })
                    KageListItem("Agents", "${state.installedAgentVersions.size} installed native agents · configure accounts and models", Icons.Default.SmartToy, onClick = { navigate("Agents") }, maxSubtitleLines = Int.MAX_VALUE)
                    KageListItem("GitHub", state.githubLogin ?: "Connect from Projects to browse repositories", Icons.Default.Code, onClick = { navigate("Projects") }, maxSubtitleLines = Int.MAX_VALUE)
                    KageListItem("Cloud PC", "Open machine controls and connection status", Icons.Default.DesktopWindows, onClick = { navigate("Cloud PC") }, maxSubtitleLines = Int.MAX_VALUE)
                    KageListItem("Settings & backup", "Connections, device access, appearance and data", Icons.Default.Settings, onClick = { navigate("Settings") }, maxSubtitleLines = Int.MAX_VALUE)
                } }
            }
        }
    }
    editing?.let { prompt ->
        var title by rememberSaveable(prompt.id) { mutableStateOf(prompt.title) }
        var body by rememberSaveable(prompt.id) { mutableStateOf(prompt.body) }
        var discard by rememberSaveable(prompt.id) { mutableStateOf(false) }
        KageSheet(onDismiss = { if (!busy) { if(title!=prompt.title || body!=prompt.body) discard=true else editing=null } }) {
            Text("Save a prompt", style = MaterialTheme.typography.titleLarge)
            Text("Stored privately on this phone. Keep passwords and API keys out of prompts.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(title, { title = it }, label = { Text("Title · up to 100 characters") }, isError = title.length > 100, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text("Prompt · up to 16,000 characters") }, isError = body.length > 16000, minLines = 5, modifier = Modifier.fillMaxWidth())
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(enabled = !busy && title.isNotBlank() && title.length <= 100 && body.isNotBlank() && body.length <= 16000, onClick = {
                val next = prompt.copy(title = title.trim(), body = body.trim())
                save(data.copy(prompts = data.prompts.filterNot { it.id == prompt.id } + next)) { editing = null }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save prompt") }
        }
        if(discard) AlertDialog(onDismissRequest={discard=false},title={Text("Discard this draft?")},text={Text("Your saved prompt stays unchanged. The edits in this sheet will be discarded.")},confirmButton={TextButton(onClick={discard=false;editing=null}) {Text("Discard")}},dismissButton={TextButton(onClick={discard=false}) {Text("Keep editing")}})
    }
    remove?.let { prompt -> AlertDialog(onDismissRequest = { if (!busy) remove = null }, title = { Text("Delete ${prompt.title}?") }, text = { Column { Text("This removes the saved prompt from your library. Existing conversations are kept."); if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error) } },
        confirmButton = { TextButton(enabled = !busy, onClick = { save(data.copy(prompts = data.prompts.filterNot { it.id == prompt.id })) { remove = null } }) { Text("Delete") } }, dismissButton = { TextButton(enabled = !busy, onClick = { remove = null }) { Text("Keep") } }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WorkbenchActions(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

@Composable internal fun WorkbenchSectionTabs(items: List<String>, selected: String, select: (String) -> Unit) {
    WorkbenchActions { items.forEach { label -> FilterChip(selected == label, { select(label) }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp)) } }
}

/** Shared outlined panels keep nested tool surfaces visually consistent. */
@Composable
fun WorkbenchCard(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    colors: CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    content: @Composable ColumnScope.() -> Unit,
) = Card(modifier, shape, colors, elevation, border, content)

@Composable
fun WorkbenchCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    colors: CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Card(onClick, modifier, enabled, shape, colors, elevation, border, interactionSource, content)

/** Inserts a reusable prompt into the existing draft; never submits a turn. */
@Composable
internal fun SavedPromptAction(insert: (String) -> Unit) {
    var opened by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var prompts by remember { mutableStateOf<List<SavedPrompt>>(emptyList()) }
    var error by remember { mutableStateOf("") }
    TextButton(onClick = { opened = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Prompts") }
    if (opened) {
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { runCatching { WorkbenchStore(File(context.filesDir, "workbench/presentation.json")).load() } }
                .onSuccess { prompts = it.prompts }.onFailure { error = "Couldn’t read saved prompts. Your saved file is retained." }
        }
        KageSheet(onDismiss = { opened = false }) {
            WorkbenchHeading("Prompt library", "Start with a good question.", "Tap a prompt to add it to your draft. You review and send it yourself.")
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (prompts.isEmpty()) Text("Save your own prompts from Overview → Prompt library.", style = MaterialTheme.typography.bodyMedium)
            (prompts + promptStarters).forEach { prompt -> KageListItem(prompt.title, prompt.body, Icons.Default.BookmarkBorder,
                onClick = { insert(prompt.body); opened = false }, maxSubtitleLines = 3) }
        }
    }
}
