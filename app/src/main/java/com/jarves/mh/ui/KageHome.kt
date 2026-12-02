package com.jarves.mh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jarves.mh.BuildConfig
import com.jarves.mh.data.*
import com.jarves.mh.model.*
import kotlinx.coroutines.launch

internal data class KageNavigation(
    val changes:List<com.jarves.mh.model.ChangeItem> = emptyList(),
    val approveSession:(com.jarves.mh.model.ToolRequest)->Unit={},val approvalBusy:Boolean=false,val approvalError:String?=null,
    val workerPaused:Boolean=false,val runControlBusy:Boolean=false,val runControlError:String?=null,val pauseWorker:(Boolean)->Unit={},val clearRunError:()->Unit={},
    val detailVisibility:(Boolean)->Unit={},val repositories:()->Unit={},val openDrawer:()->Unit={},val showChat:()->Unit={},val openChat:()->Unit={},val pickAgent:()->Unit={},val search:()->Unit={},
    val rename:()->Unit={},val pin:()->Unit={},val delete:()->Unit={},val projects:()->Unit={},
    val newProject:Boolean=false,val retry:(ChatMessage)->Unit={},val title:String="",val chatKey:String="",val agentId:String="claude-code",val agentName:String="Claude Code",val agentState:String="Ready",val projectId:String="",
)
internal val LocalKageNavigation=staticCompositionLocalOf { KageNavigation() }

@OptIn(ExperimentalMaterial3Api::class,ExperimentalFoundationApi::class)
@Composable
internal fun KageHome(state:AppUiState,viewModel:MainViewModel,projectsListState:LazyListState,initialDestination:String="Chat",initialDrawerOpen:Boolean=false,restoreLastChat:Boolean=true,workspace:@Composable () ->Unit) {
    val context=LocalContext.current
    val phoneConsents by remember {com.jarves.mh.phone.PhoneControlGate.get(context)}.pending.collectAsState()
    PhoneConsentOverlay()
    val prefs=remember {AppPreferences(context)}
    val store=remember {ChatHistoryStore(context)}
    var revision by remember {mutableIntStateOf(0)}
    var destination by rememberSaveable {mutableStateOf(initialDestination)}
    val drawer=rememberDrawerState(if(initialDrawerOpen)DrawerValue.Open else DrawerValue.Closed);val scope=rememberCoroutineScope();val snackbar=remember {SnackbarHostState()}
    var nestedDetail by remember {mutableStateOf(false)}
    var repositoryProjectAtOpen by remember {mutableStateOf("")}
    var repositoryPicker by remember {mutableStateOf(false)}
    var parallelBoard by remember {mutableStateOf(false)}
    val parallelBoardRequest by com.jarves.mh.runtime.ParallelBoardNavigation.requests.collectAsState()
    LaunchedEffect(parallelBoardRequest) {
        if(parallelBoardRequest!=0L) {parallelBoard=true;com.jarves.mh.runtime.ParallelBoardNavigation.consume(parallelBoardRequest)}
    }
    var addSheet by remember {mutableStateOf(false)};var picker by remember {mutableStateOf(false)};var search by remember {mutableStateOf(false)}
    var query by rememberSaveable {mutableStateOf("")};var showArchived by rememberSaveable {mutableStateOf(false)}
    var renameEntry by remember {mutableStateOf<HistoryEntry?>(null)};var titleDraft by remember {mutableStateOf("")}
    var expandedProject by rememberSaveable {mutableStateOf("")}
    val entries=remember(state.projects,state.projectChats,state.messages,revision) {state.projects.flatMap { project ->
        (if(state.activeProject?.id==project.id)state.projectChats else prefs.loadProjectChats(project.id)).map {chat ->
            HistoryEntry(project,chat,store.title(chat),store.flag(chat.id,"pinned"))
        }
    }.sortedByDescending {it.chat.updatedAtMillis}}
    val current=entries.firstOrNull {it.chat.id==state.activeChatId}
    val selectedAgent=viewModel.agentRows(state).firstOrNull {it.selected}
    fun closeDrawer() {scope.launch {drawer.close()}}
    fun open(entry:HistoryEntry) {
        if(state.isRunning && state.activeProject?.id!=entry.project.id)return
        viewModel.openProject(entry.project);viewModel.switchChat(entry.chat.id)
        destination="Chat";closeDrawer()
    }
    fun resumeChat() {
        destination="Chat"
        if(state.activeProject!=null) {viewModel.openProject(state.activeProject);return}
        val last=entries.firstOrNull {it.project.id==store.lastProject && it.chat.id==store.lastChat} ?: entries.firstOrNull {store.visible(it.chat.id)}
        if(last!=null)open(last) else viewModel.createProject("Chats")
    }
    fun changeFlag(entry:HistoryEntry,field:String,value:Boolean) {
        store.flag(entry.chat.id,field,value);revision++
        if(field in setOf("deleted","archived"))scope.launch {
            val result=snackbar.showSnackbar(if(field=="deleted")"Chat deleted" else "Chat archived","Undo",duration=SnackbarDuration.Short)
            if(result==SnackbarResult.ActionPerformed){store.flag(entry.chat.id,field,!value);revision++}
        }
        if(entry.chat.id==state.activeChatId && field in setOf("deleted","archived") && value)viewModel.createChat()
    }
    LaunchedEffect(Unit) {if(restoreLastChat) {resumeChat();if(state.phoneAgentName==null)viewModel.openAgent(selectedAgent?.id?:"claude-code")}}
    LaunchedEffect(state.activeProject?.id,state.gitCloneRunning) {if(repositoryPicker && !state.gitCloneRunning && state.activeProject?.id.orEmpty()!=repositoryProjectAtOpen) {repositoryPicker=false;destination="Chat"}}
    LaunchedEffect(state.activeChatId) {
        if(state.activeChatId!=null && destination in setOf("Projects","New project")) destination="Chat"
    }
    LaunchedEffect(state.activeProject?.id,state.activeChatId,state.phoneInstalling) {
        if(state.activeProject!=null && state.activeChatId!=null) {
            store.lastProject=state.activeProject.id;store.lastChat=state.activeChatId
            val saved=store.text(state.activeChatId,"agent",store.text("project:${state.activeProject.id}","agent",store.lastAgent))
            if(saved.isNotBlank() && saved!=selectedAgent?.id && !state.isRunning)viewModel.openAgent(saved)
        }
    }
    LaunchedEffect(destination,state.messages.lastOrNull()?.text,state.isRunning) {
        state.activeChatId?.let {id ->
            val unread=destination!="Chat" && state.messages.lastOrNull()?.let {!it.fromUser && !it.text.startsWith("Hi! Tell me")}==true
            if(store.flag(id,"unread")!=unread){store.flag(id,"unread",unread);revision++}
        }
    }
    val nav=KageNavigation(
        changes=state.changes,approveSession=viewModel::answerApprovalForSession,approvalBusy=state.approvalReplyBusy,approvalError=state.approvalReplyError,
        workerPaused=state.localWorkerPaused,runControlBusy=state.runControlBusy,runControlError=state.runControlError,pauseWorker=viewModel::setLocalWorkerPaused,clearRunError=viewModel::dismissRunControlError,
        detailVisibility={nestedDetail=it},repositories={repositoryProjectAtOpen=state.activeProject?.id.orEmpty();repositoryPicker=true;viewModel.refreshGitHubRepositories();viewModel.refreshRepositoryContext()},openDrawer={scope.launch {drawer.open()}},showChat={destination="Chat"},openChat={resumeChat()},pickAgent={picker=true},search={query="";search=true},
        rename={current?.let {renameEntry=it;titleDraft=it.title}},pin={current?.let {changeFlag(it,"pinned",!it.pinned)}},
        delete={current?.let {changeFlag(it,"deleted",true)}},projects={destination="Projects";closeDrawer()},
        retry={message -> val prompt=if(message.fromUser)message.text else state.messages.takeWhile {it.id!=message.id}.lastOrNull {it.fromUser}?.text; if(!prompt.isNullOrBlank()&&!state.isRunning)viewModel.sendPrompt(prompt)},
        newProject=destination=="New project",title=current?.title.orEmpty(),chatKey=state.activeChatId.orEmpty(),agentId=selectedAgent?.id?:"claude",agentName=selectedAgent?.name?:"Claude Code",agentState=selectedAgent?.state?:"Needs sign-in",projectId=state.activeProject?.id.orEmpty(),
    )
    BackHandler(destination!="Chat" && !drawer.isOpen) {resumeChat()}
    BackHandler(drawer.isOpen) {closeDrawer()}
    ModalNavigationDrawer(drawerState=drawer,drawerContent={
        ModalDrawerSheet(modifier=Modifier.fillMaxHeight().fillMaxWidth(.85f),drawerShape=RoundedCornerShape(topEnd=24.dp,bottomEnd=24.dp),drawerContainerColor=MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                KageAgentMark("kage",40);Column(Modifier.weight(1f)){Text("kage",style=MaterialTheme.typography.titleLarge);Text("Personal workspace",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                IconButton(onClick={destination="Settings";closeDrawer()}) {Icon(Icons.Default.Settings,"Settings")}
            }
            FilledTonalButton(onClick={addSheet=true},modifier=Modifier.padding(horizontal=16.dp).fillMaxWidth().heightIn(min=48.dp)) {Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("Create new")}
            Surface(onClick={query="";search=true},shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.padding(16.dp).fillMaxWidth()) {
                Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {Icon(Icons.Default.Search,null);Text("Search everything",color=MaterialTheme.colorScheme.onSurfaceVariant)}
            }
            LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(horizontal=8.dp,vertical=4.dp)) {
                val visible=entries.filter {if(showArchived)store.flag(it.chat.id,"archived")&&!store.flag(it.chat.id,"deleted") else store.visible(it.chat.id)}
                if(visible.isEmpty())item {KageEmptyState("A fresh start","Your conversations will appear here.")}
                val groups=visible.groupBy {if(it.pinned)"Pinned" else historyGroup(it.chat.updatedAtMillis)}
                listOf("Pinned","Today","Yesterday","Previous 7 days","Older").forEach {group ->
                    groups[group]?.let {rows ->
                        item(key="header-$group") {Text(if(showArchived)"Archived · $group" else group,Modifier.padding(horizontal=12.dp,vertical=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                        items(rows,key={it.project.id+it.chat.id}) {entry ->
                            var menu by remember {mutableStateOf(false)}
                            Box(Modifier.combinedClickable(onClick={open(entry)},onLongClick={menu=true})) {
                                KageListItem(entry.title,entry.project.name,selected=entry.chat.id==state.activeChatId,onClick={open(entry)},trailing={IconButton(onClick={menu=true}) {Icon(Icons.Default.MoreHoriz,"Actions for ${entry.title}")}})
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                                    DropdownMenuItem(text={Text("Rename")},onClick={menu=false;renameEntry=entry;titleDraft=entry.title})
                                    DropdownMenuItem(text={Text(if(entry.pinned)"Unpin" else "Pin")},onClick={menu=false;changeFlag(entry,"pinned",!entry.pinned)})
                                    DropdownMenuItem(text={Text(if(showArchived)"Restore" else "Archive")},onClick={menu=false;changeFlag(entry,"archived",!showArchived)})
                                    DropdownMenuItem(text={Text("Delete",color=MaterialTheme.colorScheme.error)},onClick={menu=false;changeFlag(entry,"deleted",true)})
                                }
                            }
                        }
                    }
                }
                item {KageListItem("NEX","Connections and workspace tools",Icons.Default.AutoAwesome,onClick={destination="NEX";closeDrawer()})}
                item {KageListItem("Activity","Recent agent and device events",Icons.Default.History,onClick={destination="Activity";closeDrawer()})}
                item {Text("Projects",Modifier.padding(12.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                state.projects.forEach {project ->
                    val chats=entries.filter {it.project.id==project.id && store.visible(it.chat.id)}
                    item(key="project-${project.id}") {KageListItem(project.name,"${chats.size} chats",Icons.Default.Folder,onClick={expandedProject=if(expandedProject==project.id)"" else project.id},trailing={Icon(Icons.Default.ExpandMore,null)})}
                    if(expandedProject==project.id)items(chats,key={"project-chat-${project.id}-${it.chat.id}"}) {entry ->Box(Modifier.padding(start=16.dp)) {KageListItem(entry.title,onClick={open(entry)})}}
                }
            }
            HorizontalDivider(Modifier.padding(horizontal=16.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                listOf("Agents" to Icons.Default.SmartToy,"Cloud PC" to Icons.Default.DesktopWindows,"Settings" to Icons.Default.Settings).forEach {(label,icon) ->IconButton(onClick={destination=label;closeDrawer()}) {Icon(icon,label)}}
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={destination="Projects";closeDrawer()}) {Text("Projects")}
                TextButton(onClick={showArchived=!showArchived}) {Text(if(showArchived)"History" else "Archived")}
                Spacer(Modifier.weight(1f));Text(BuildConfig.VERSION_NAME,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }) {
        CompositionLocalProvider(LocalKageNavigation provides nav) {
            Scaffold(contentWindowInsets=WindowInsets(0,0,0,0),snackbarHost={KageSnackbar(snackbar)},bottomBar={
                if(showKageBottomBar(destination, state.activeChatId != null, nestedDetail || phoneConsents.isNotEmpty() || parallelBoard || addSheet || picker || search || repositoryPicker || renameEntry != null || drawer.isOpen, WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)>0)) {
                    Surface(color=MaterialTheme.colorScheme.background,tonalElevation=2.dp) {
                        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Surface(Modifier.weight(1f),shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surface,border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
                                Row {
                                    listOf("Agents","Cloud PC","Settings").forEach {label ->
                                        val selected=destination==label
                                        NavigationBarItem(selected=selected,onClick={destination=label},icon={Icon(when(label){"Agents"->if(selected)Icons.Filled.SmartToy else Icons.Outlined.SmartToy;"Cloud PC"->if(selected)Icons.Filled.DesktopWindows else Icons.Outlined.DesktopWindows;else->if(selected)Icons.Filled.Settings else Icons.Outlined.Settings},null)},label={Text(label,style=MaterialTheme.typography.labelSmall)},alwaysShowLabel=true)
                                    }
                                }
                            }
                            KageChatBubble(state.isRunning || entries.any {store.flag(it.chat.id,"unread")}) {resumeChat()}
                        }
                    }
                }
            }) {padding ->Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding().consumeWindowInsets(WindowInsets.statusBars)) {
                KageOfflineBanner()
                Box(Modifier.weight(1f)) {
                AnimatedContent(destination,transitionSpec={fadeIn(tween(200)) togetherWith fadeOut(tween(150))},label="Kage destination") {screen ->
                    if(screen=="Chat") {
                        if(state.activeProject!=null)workspace() else Column {KageTopBar("Chat",navigation={IconButton(onClick=nav.openDrawer){Icon(Icons.Default.Menu,"Open history")}});KageChatGreeting(nav.agentName,nav.agentId){viewModel.createProject("Chats")}}
                    } else RootScreenHost(state,viewModel,projectsListState,when(screen){"Agents"->RootScreen.AGENT;"Cloud PC"->RootScreen.CLOUD_PC;"Settings"->RootScreen.SETTINGS;"NEX"->RootScreen.NEX;"Activity"->RootScreen.ACTIVITY;else->RootScreen.PROJECTS},embedded=true)
                }
            }}}
        }
    }
    state.agentSetupId?.let { id ->
        androidx.compose.ui.window.Dialog(onDismissRequest={viewModel.dismissAgentSetup()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,dismissOnBackPress=false,dismissOnClickOutside=false)) {
            AgentSetupRoute(id,state,viewModel)
        }
    }
    if(repositoryPicker) KageSheet(onDismiss={repositoryPicker=false}) {
        Text("GitHub repositories",style=MaterialTheme.typography.titleLarge)
        Text("Choose a repository to open its local project, or clone it into a new project. Running turns keep their existing workspace.",style=MaterialTheme.typography.bodySmall)
        if(state.activeProject!=null) RepositoryContext(state.repositoryContext,
            state.isRunning || state.projectTerminalRunning || state.androidBuildRunning || state.gitCloneRunning || state.changes.isNotEmpty() || state.openedFile?.dirty==true || state.openedFile?.saving==true,
            viewModel::refreshRepositoryContext,viewModel::switchRepositoryBranch,viewModel::loadRepositoryReferences,
            { reference -> viewModel.promptRepositoryReference(reference);repositoryPicker=false;destination="Chat" })
        if(state.githubAuthStatus != GitHubAuthStatus.CONNECTED) {
            Text(state.githubMessage ?: "Connect GitHub from Projects to browse your repositories.")
            Button(onClick={repositoryPicker=false;destination="Projects"}) {Text("Open Projects · connect GitHub")}
        } else {
            var repoQuery by remember {mutableStateOf("")}
            OutlinedTextField(repoQuery,{repoQuery=it},label={Text("Find repository")},singleLine=true,modifier=Modifier.fillMaxWidth())
            if(state.githubRepositoriesLoading || state.gitCloneRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.gitCloneMessage?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
            TextButton(onClick=viewModel::refreshGitHubRepositories,enabled=!state.githubRepositoriesLoading) {Text("Refresh repositories")}
            LazyColumn(Modifier.heightIn(max=440.dp)) {
                items(state.githubRepositories.filter {it.fullName.contains(repoQuery,true)},key={it.fullName}) {repo ->
                    KageListItem(repo.fullName,"${if(repo.private) "Private" else "Public"} · ${repo.defaultBranch}",onClick={
                        if(!state.isRunning && !state.gitCloneRunning) {
                            val existing=state.projects.firstOrNull {it.description=="GitHub · ${repo.fullName}"}
                            if(existing!=null) {viewModel.openProject(existing);destination="Chat";repositoryPicker=false}
                            else viewModel.cloneGitHubRepository(repo)
                        }
                    })
                }
            }
            if(state.githubRepositories.isEmpty() && !state.githubRepositoriesLoading) Text("No repositories loaded. Refresh or check your GitHub connection.",style=MaterialTheme.typography.bodySmall)
            if(state.isRunning) Text("Stop or finish this turn before changing repositories.",color=MaterialTheme.colorScheme.error)
        }
    }
    if(addSheet)KageSheet(onDismiss={addSheet=false}) {
        Text("Make something",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(12.dp))
        KageListItem("New chat","A fresh conversation with your agent",Icons.Default.ChatBubbleOutline,onClick={addSheet=false;closeDrawer();destination="Chat";if(state.activeProject==null)viewModel.createProject("Chats") else viewModel.createChat()})
        KageListItem("New project","A dedicated workspace for your code",Icons.Default.CreateNewFolder,onClick={addSheet=false;closeDrawer();destination="New project"})
    }
    if(picker)KageSheet(onDismiss={picker=false}) {
        Text("Choose your agent",style=MaterialTheme.typography.titleLarge,modifier=Modifier.padding(12.dp))
        AgentSkillsAction(nav.agentId,state.activeProject?.id)
        KageListItem("Parallel tasks","Separate worktrees · review reports before merging",Icons.Default.AccountTree,onClick={picker=false;parallelBoard=true},maxSubtitleLines=Int.MAX_VALUE)
        LazyColumn(Modifier.heightIn(max=520.dp)) {items(viewModel.agentRows(state),key={it.id}) {agent ->
            KageListItem(agent.name,agent.description,selected=agent.selected,enabled=agent.enabled,maxTitleLines=Int.MAX_VALUE,maxSubtitleLines=Int.MAX_VALUE,onClick={
                picker=false
                if(!state.isRunning) {
                    viewModel.showAgentSetup(agent.id)

                }
            },leading={KageAgentMark(agent.id)},trailing={if(agent.selected)Icon(Icons.Default.Check,"Current agent") else KageChip(agent.state)})
        }}
    }
    if(parallelBoard)ParallelTaskBoard(state,viewModel,onDismiss={parallelBoard=false},onAgents={parallelBoard=false;destination="Agents";viewModel.openAgent("mimo")},onReport={parallelBoard=false;destination="Chat"},onTerminal={parallelBoard=false;destination="Chat"})
    if(search)KageSheet(onDismiss={search=false}) {
        OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth(),placeholder={Text("Search chats, projects and messages")},leadingIcon={Icon(Icons.Default.Search,null)},singleLine=true)
        var results by remember {mutableStateOf<List<HistoryEntry>>(emptyList())}
        var searching by remember {mutableStateOf(false)}
        LaunchedEffect(query,entries) {
            searching=true
            results=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {if(query.isBlank())entries.filter {store.visible(it.chat.id)}.take(20) else entries.filter {store.visible(it.chat.id)}.mapNotNull {entry ->
            val message=prefs.loadMessages(entry.project.id,entry.chat.id).firstOrNull {it.text.contains(query,true)}?.text
            if(entry.title.contains(query,true)||entry.project.name.contains(query,true)||message!=null)entry.copy(match=message?.replace('\n',' ')?.take(100).orEmpty()) else null
        }}
            searching=false
        }
        if(searching)KageSkeleton(Modifier.fillMaxWidth().padding(12.dp))
        LazyColumn(Modifier.heightIn(max=520.dp)) {items(results,key={it.project.id+it.chat.id}) {entry ->KageListItem(entry.title,entry.match.ifBlank {entry.project.name},onClick={search=false;open(entry)})};if(results.isEmpty())item {KageEmptyState("No matches","Try a chat title, project or something you wrote.",Icons.Default.Search)}}
    }
    renameEntry?.let {entry ->KageSheet(onDismiss={renameEntry=null}) {
        Text("Rename chat",style=MaterialTheme.typography.titleLarge)
        OutlinedTextField(titleDraft,{titleDraft=it},label={Text("Chat title")},singleLine=true,modifier=Modifier.fillMaxWidth())
        Button(onClick={store.put(entry.chat.id,"title",titleDraft.trim());revision++;renameEntry=null},enabled=titleDraft.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=12.dp).heightIn(min=48.dp)) {Text("Save")}
    }}
}

internal fun showKageBottomBar(destination: String, chatOpen: Boolean, modalOpen: Boolean, keyboardOpen: Boolean): Boolean =
    !keyboardOpen && !modalOpen && destination != "Cloud PC" && !(destination == "Chat" && chatOpen)
