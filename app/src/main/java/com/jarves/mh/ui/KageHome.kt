package com.jarves.mh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.sp
import com.jarves.mh.BuildConfig
import com.jarves.mh.data.*
import com.jarves.mh.model.*
import kotlinx.coroutines.launch

internal data class KageNavigation(
    val navigate:(String)->Unit={},
    val changes:List<com.jarves.mh.model.ChangeItem> = emptyList(),
    val approveSession:(com.jarves.mh.model.ToolRequest)->Unit={},val approvalBusy:Boolean=false,val approvalError:String?=null,
    val workerPaused:Boolean=false,val runControlBusy:Boolean=false,val runControlError:String?=null,val pauseWorker:(Boolean)->Unit={},val clearRunError:()->Unit={},
    val detailVisibility:(Boolean)->Unit={},val repositories:()->Unit={},val openDrawer:()->Unit={},val showChat:()->Unit={},val openChat:()->Unit={},val pickAgent:()->Unit={},val search:()->Unit={},
    val rename:()->Unit={},val pin:()->Unit={},val delete:()->Unit={},val projects:()->Unit={},
    val newProject:Boolean=false,val retry:(ChatMessage)->Unit={},val title:String="",val chatKey:String="",val agentId:String="claude-code",val agentName:String="Claude Code",val agentState:String="Ready",val projectId:String="",
)
internal val LocalKageNavigation=staticCompositionLocalOf { KageNavigation() }

@OptIn(ExperimentalMaterial3Api::class,ExperimentalFoundationApi::class,ExperimentalLayoutApi::class)
@Composable
internal fun KageHome(state:AppUiState,viewModel:MainViewModel,projectsListState:LazyListState,initialDestination:String="Overview",initialDrawerOpen:Boolean=false,restoreLastChat:Boolean=true,workspace:@Composable () ->Unit) {
    val context=LocalContext.current
    val motion=motionEnabled()
    val phoneConsents by remember {com.jarves.mh.phone.PhoneControlGate.get(context)}.pending.collectAsState()
    PhoneConsentOverlay()
    val prefs=remember {AppPreferences(context)}
    val store=remember {ChatHistoryStore(context)}
    var revision by remember {mutableIntStateOf(0)}
    var taskFilter by rememberSaveable {mutableStateOf(PhoneTaskFilter.RUNNING)}
    var taskFiltersOpen by remember {mutableStateOf(false)}
    var entryActions by remember {mutableStateOf<HistoryEntry?>(null)}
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
    LaunchedEffect(Unit) {if(restoreLastChat && initialDestination=="Chat") {resumeChat();if(state.phoneAgentName==null)viewModel.selectOriginalAgent(com.jarves.mh.model.AgentKind.fromStored(selectedAgent?.id))}}
    LaunchedEffect(state.activeProject?.id,state.gitCloneRunning) {if(repositoryPicker && !state.gitCloneRunning && state.activeProject?.id.orEmpty()!=repositoryProjectAtOpen) {repositoryPicker=false;destination="Chat"}}
    LaunchedEffect(state.activeChatId) {
        if(state.activeChatId!=null && destination in setOf("Projects","New project")) destination="Chat"
    }
    LaunchedEffect(state.activeProject?.id,state.activeChatId,state.phoneInstalling) {
        if(state.activeProject!=null && state.activeChatId!=null) {
            store.lastProject=state.activeProject.id;store.lastChat=state.activeChatId
            val saved=store.text(state.activeChatId,"agent",store.text("project:${state.activeProject.id}","agent",store.lastAgent))
            if(saved.isNotBlank() && saved!=selectedAgent?.id && !state.isRunning)viewModel.selectOriginalAgent(com.jarves.mh.model.originalAgentKinds.firstOrNull {it.stableId==saved} ?: com.jarves.mh.model.AgentKind.CLAUDE_CODE)
        }
    }
    LaunchedEffect(destination,state.messages.lastOrNull()?.text,state.isRunning) {
        state.activeChatId?.let {id ->
            val unread=destination!="Chat" && state.messages.lastOrNull()?.let {!it.fromUser && !it.text.startsWith("Hi! Tell me")}==true
            if(store.flag(id,"unread")!=unread){store.flag(id,"unread",unread);revision++}
        }
    }
    val nav=KageNavigation(
        navigate={destination=it},
        changes=state.changes,approveSession=viewModel::answerApprovalForSession,approvalBusy=state.approvalReplyBusy,approvalError=state.approvalReplyError,
        workerPaused=state.localWorkerPaused,runControlBusy=state.runControlBusy,runControlError=state.runControlError,pauseWorker=viewModel::setLocalWorkerPaused,clearRunError=viewModel::dismissRunControlError,
        detailVisibility={nestedDetail=it},repositories={repositoryProjectAtOpen=state.activeProject?.id.orEmpty();repositoryPicker=true;viewModel.refreshGitHubRepositories();viewModel.refreshRepositoryContext()},openDrawer={scope.launch {drawer.open()}},showChat={destination="Chat"},openChat={resumeChat()},pickAgent={picker=true},search={query="";search=true},
        rename={current?.let {renameEntry=it;titleDraft=it.title}},pin={current?.let {changeFlag(it,"pinned",!it.pinned)}},
        delete={current?.let {changeFlag(it,"deleted",true)}},projects={destination="Projects";closeDrawer()},
        retry={message -> val prompt=if(message.fromUser)message.text else state.messages.takeWhile {it.id!=message.id}.lastOrNull {it.fromUser}?.text; if(!prompt.isNullOrBlank()&&!state.isRunning)viewModel.sendPrompt(prompt)},
        newProject=destination=="New project",title=current?.title.orEmpty(),chatKey=state.activeChatId.orEmpty(),agentId=selectedAgent?.id?:"claude",agentName=selectedAgent?.name?:"Claude Code",agentState=selectedAgent?.state?:"Needs sign-in",projectId=state.activeProject?.id.orEmpty(),
    )
    BackHandler(destination !in setOf("Chat","Overview") && !drawer.isOpen) {destination="Overview"}
    BackHandler(drawer.isOpen) {closeDrawer()}
    ModalNavigationDrawer(drawerState=drawer,drawerContent={
        ModalDrawerSheet(modifier=Modifier.fillMaxHeight().fillMaxWidth(.85f),drawerShape=RoundedCornerShape(topEnd=24.dp,bottomEnd=24.dp),drawerContainerColor=MaterialTheme.colorScheme.surface) {
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) { CommaNavigationIndex(destination, navigate={destination=it;closeDrawer()}, search={search=true;closeDrawer()}, create={addSheet=true;closeDrawer()}) }
            HorizontalDivider(Modifier.padding(horizontal=16.dp))
            NavigationDrawerItem(label={Text("Settings")},selected=destination=="Settings",icon={Icon(Icons.Outlined.Settings,null)},onClick={destination="Settings";closeDrawer()},modifier=Modifier.padding(12.dp),shape=RoundedCornerShape(8.dp))
            Text(BuildConfig.VERSION_NAME,Modifier.padding(horizontal=24.dp,vertical=8.dp),style=MaterialTheme.typography.bodySmall)
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }) {
        CompositionLocalProvider(LocalKageNavigation provides nav) {
            Scaffold(contentWindowInsets=WindowInsets(0,0,0,0),snackbarHost={KageSnackbar(snackbar)},bottomBar={
                if(destination in setOf("Overview","Inbox","Apps","Settings")) Column {
                    if(destination=="Overview")PhoneStatusBar(taskFilter){taskFilter=it}
                    PhoneBottomNavigation(destination,entries.any {store.flag(it.chat.id,"unread")},state.githubLogin?.firstOrNull()?.uppercase()?:"K",navigate={if(it=="Inbox")showArchived=false;destination=it},assistant={resumeChat()})
                } else Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }) {padding ->Column(Modifier.fillMaxSize().padding(padding).statusBarsPadding().consumeWindowInsets(WindowInsets.statusBars)) {
                if(destination !in setOf("Overview","Inbox","Apps","Settings","Chat")) KageOfflineBanner()
                if(destination !in setOf("Overview","Inbox","Apps","Settings","Chat")) CommaRouteHeader(commaRoutes.firstOrNull {it.destination==destination}?.title ?: destination, nav.openDrawer) {
                    if(state.activeProject!=null) IconButton(onClick={resumeChat()}) {Icon(Icons.Outlined.ChatBubbleOutline,"Resume conversation")}
                    if(destination=="Projects") IconButton(onClick={destination="NEX"}) {Icon(Icons.Outlined.Inventory2,"NEX collections")}
                    IconButton(onClick={addSheet=true}) {Icon(Icons.Outlined.Add,"Create new")}
                }
                Box(Modifier.weight(1f)) {
                AnimatedContent(destination,transitionSpec={fadeIn(tween(if(motion) 220 else 0)) togetherWith fadeOut(tween(if(motion) 120 else 0))},label="Kage destination") {screen ->
                    if(screen=="Chat") {
                        if(state.activeProject!=null)workspace() else Column {KageTopBar("Chat",navigation={IconButton(onClick=nav.openDrawer){Icon(Icons.Default.Menu,"Open history")}});KageChatGreeting(nav.agentName,nav.agentId){viewModel.createProject("Chats")}}
                    } else if(screen=="Overview") PhoneHome(state,current,taskFilter,search={search=true},create={addSheet=true},filterAction={taskFiltersOpen=true},archive={showArchived=true;destination="Inbox"},connections={destination="Connections"},resume={resumeChat()})
                    else if(screen=="Apps") PhoneApps(state.projects,open={viewModel.openProject(it);destination="Chat"},create={addSheet=true})
                    else if(screen=="Settings") PhoneSettings(state,navigate={destination=it},archive={showArchived=true;destination="Inbox"},signOut=viewModel::disconnectGitHub)
                    else if(screen.startsWith("Settings detail:")) androidx.compose.runtime.key(screen) {RestoredSettings(state,viewModel,screen.substringAfter(":")){destination="Settings"}}
                    else if(screen=="Inbox") Column {
                        PhoneTitle(if(showArchived)"Archived" else "Inbox") {
                            IconButton(onClick={taskFiltersOpen=true}){Icon(Icons.Outlined.FilterList,"Filter inbox")}
                            Box {
                                var inboxMenu by remember {mutableStateOf(false)}
                                IconButton(onClick={inboxMenu=true}){Icon(Icons.Outlined.MoreHoriz,"Inbox actions")}
                                DropdownMenu(inboxMenu,{inboxMenu=false}) {
                                    DropdownMenuItem(text={Text("Search conversations")},onClick={inboxMenu=false;search=true})
                                    DropdownMenuItem(text={Text(if(showArchived)"Show inbox" else "Archived tasks")},onClick={inboxMenu=false;showArchived=!showArchived})
                                    DropdownMenuItem(text={Text("New conversation or project")},onClick={inboxMenu=false;addSheet=true})
                                }
                            }
                        }
                        LazyColumn(contentPadding=PaddingValues(horizontal=17.dp,vertical=14.dp)) {
                            val visible=entries.filter {if(showArchived) store.flag(it.chat.id,"archived")&&!store.flag(it.chat.id,"deleted") else store.visible(it.chat.id)}
                            visible.groupBy {phoneHistoryDateLabel(it.chat.updatedAtMillis)}.forEach {(date,group)->
                                item(key="date-$date") {Text(date,Modifier.padding(bottom=12.dp,top=if(date==visible.firstOrNull()?.let {phoneHistoryDateLabel(it.chat.updatedAtMillis)})0.dp else 16.dp),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                                items(group,key={it.project.id+it.chat.id}) {entry ->
                                    PhoneTaskRow(entry.title,if(entry.chat.id==state.activeChatId)phoneCurrentTaskFilter(state)else if(store.flag(entry.chat.id,"unread"))PhoneTaskFilter.REVIEW else null,phoneRelativeTime(entry.chat.updatedAtMillis),store.flag(entry.chat.id,"unread"),{open(entry)},{entryActions=entry})
                                }
                            }
                            if(visible.isEmpty())item {Text(if(showArchived)"No archived conversations"else "Your inbox is empty",style=MaterialTheme.typography.bodyMedium)}
                        }
                    }
                    else if(screen=="Drive") Column {
                        Text("Project files",Modifier.padding(16.dp),style=MaterialTheme.typography.titleMedium)
                        Text("Choose a workspace, then open Files from its conversation actions.",Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.bodyMedium)
                        WorkbenchScreen(state,open={viewModel.openProject(it);destination="Chat"},navigate={destination=it},resume={resumeChat()})
                    }
                    else if(screen=="Plugins") Column {
                        TextButton(onClick={destination="Connections"}) {Text("Integrations & marketplace")}
                        Box(Modifier.weight(1f)) { PluginsScreen(nav.agentId,pluginAgentTargets()) {destination="Overview"} }
                    }
                    else if(screen in setOf("Automation","Connections")) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        ConnectionsContent(automationOnly=screen=="Automation")
                    }
                    else if(screen=="Tools") ToolDirectory {destination=it}
                    else if(screen=="Library") WorkbenchScreen(state,open={viewModel.openProject(it);destination="Chat"},navigate={destination=it},resume={resumeChat()})
                    else RootScreenHost(state,viewModel,projectsListState,when(screen){"Agents"->RootScreen.AGENT;"Cloud PC"->RootScreen.CLOUD_PC;"Settings"->RootScreen.SETTINGS;"NEX"->RootScreen.NEX;"Activity"->RootScreen.ACTIVITY;else->RootScreen.PROJECTS},embedded=true)
                }
            }}}
        }
    }
    if(taskFiltersOpen)KageSheet(onDismiss={taskFiltersOpen=false}) {
        Text("Tasks & workspaces",style=MaterialTheme.typography.titleLarge)
        PhoneTaskFilter.entries.forEach {filter->TextButton(onClick={taskFilter=filter;taskFiltersOpen=false;destination="Overview"}){Text(filter.label)}}
        TextButton(onClick={taskFiltersOpen=false;destination="Projects"}){Text("All projects")}
        TextButton(onClick={taskFiltersOpen=false;showArchived=true;destination="Inbox"}){Text("Archived tasks")}
        TextButton(onClick={taskFiltersOpen=false;search=true}){Text("Search conversations")}
    }
    entryActions?.let {entry->KageSheet(onDismiss={entryActions=null}) {
        Text(entry.title,style=MaterialTheme.typography.titleLarge)
        TextButton(onClick={entryActions=null;renameEntry=entry;titleDraft=entry.title}){Text("Rename")}
        TextButton(onClick={entryActions=null;changeFlag(entry,"pinned",!entry.pinned)}){Text(if(entry.pinned)"Unpin" else "Pin")}
        TextButton(onClick={entryActions=null;changeFlag(entry,"archived",!showArchived)}){Text(if(showArchived)"Restore" else "Archive")}
        TextButton(onClick={entryActions=null;changeFlag(entry,"deleted",true)}){Text("Delete")}
    }}
    state.agentSetupId?.let { id ->
        androidx.compose.ui.window.Dialog(onDismissRequest={viewModel.dismissAgentSetup()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,dismissOnBackPress=false,dismissOnClickOutside=false)) {
            OriginalAgentHub(state,viewModel,onClose=viewModel::dismissAgentSetup)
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
    if(picker) AgentSwitchSheet(
        selected=state.agentKind.takeIf { it in com.jarves.mh.model.originalAgentKinds } ?: com.jarves.mh.model.AgentKind.CLAUDE_CODE,
        onSelect={kind -> picker=false;viewModel.selectOriginalAgent(kind)}, onDismiss={picker=false},
        workspaceActions={
            AgentSkillsAction(nav.agentId,state.activeProject?.id)
            KageListItem("Parallel tasks","Separate worktrees · review reports before merging",Icons.Default.AccountTree,onClick={picker=false;parallelBoard=true},maxSubtitleLines=Int.MAX_VALUE)
        },
    )
    if(parallelBoard)ParallelTaskBoard(state,viewModel,onDismiss={parallelBoard=false},onReport={parallelBoard=false;destination="Chat"},onTerminal={parallelBoard=false;destination="Chat"})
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
