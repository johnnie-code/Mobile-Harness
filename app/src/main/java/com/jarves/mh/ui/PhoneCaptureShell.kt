package com.jarves.mh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.data.HistoryEntry
import com.jarves.mh.BuildConfig
import com.jarves.mh.model.Project
import java.time.LocalTime

/** Independent Compose translation of the five owner-supplied Android captures. */
@Composable internal fun PhoneGlass(modifier:Modifier=Modifier, selected:Boolean=false, content:@Composable ()->Unit) {
    val dark=MaterialTheme.colorScheme.background.red<.3f
    val base=if(dark) Color(0xFF262729) else Color(0xFFEDEDEF)
    Box(modifier.clip(RoundedCornerShape(50)).background(Brush.verticalGradient(listOf(if(dark)Color(0xFF3D3E40)else Color(0xFFF9F9FA),base,base,if(dark)Color(0xFF303133)else Color(0xFFE4E4E6))))
        .border(1.dp,if(dark)Color(0xFF555659)else Color(0xFFD3D3D5),RoundedCornerShape(50)).padding(3.dp),contentAlignment=Alignment.Center) {content()}
}

@Composable internal fun PhoneAssistantMark(modifier:Modifier=Modifier) {
    val foreground=MaterialTheme.colorScheme.onSurface
    val hole=MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.size(24.dp)) {
        drawCircle(foreground,radius=size.minDimension*.42f)
        drawCircle(hole,radius=size.minDimension*.24f,center=center+androidx.compose.ui.geometry.Offset(size.width*.23f,size.height*.23f))
        drawCircle(foreground,radius=size.minDimension*.11f,center=center+androidx.compose.ui.geometry.Offset(size.width*.25f,size.height*.25f))
    }
}
@Composable internal fun PhoneCircle(icon:ImageVector,description:String,onClick:()->Unit,modifier:Modifier=Modifier,assistant:Boolean=false) {
    Box(modifier.size(48.dp).clickable(role=Role.Button,onClick=onClick).semantics {contentDescription=description},contentAlignment=Alignment.Center) {
        PhoneGlass(Modifier.size(36.dp)) {if(assistant)PhoneAssistantMark(Modifier.size(22.dp))else Icon(icon,null,Modifier.size(22.dp))}
    }
}

@Composable internal fun PhoneBottomNavigation(destination:String,unread:Boolean,initial:String,navigate:(String)->Unit,assistant:()->Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp).navigationBarsPadding(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
        PhoneGlass(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                listOf(Triple("Overview","Home",Icons.Outlined.Home),Triple("Inbox","Inbox",Icons.Outlined.Inbox),Triple("Apps","Apps",Icons.Outlined.GridView),Triple("Settings","Settings",Icons.Outlined.AccountCircle)).forEach {(route,label,icon)->
                    val selected=destination==route
                    Box(Modifier.weight(1f).heightIn(min=48.dp).clip(CircleShape).background(if(selected)MaterialTheme.colorScheme.onSurface.copy(alpha=.11f)else Color.Transparent)
                        .selectable(selected=selected,role=Role.Tab,onClick={navigate(route)}).semantics {contentDescription=label},contentAlignment=Alignment.Center) {
                        if(route=="Settings") Surface(shape=CircleShape,color=Color(0xFF3B7BFA),modifier=Modifier.size(maxOf(26f,18f*LocalDensity.current.fontScale).dp)) {Box(contentAlignment=Alignment.Center){Text(initial,color=Color.White,fontSize=14.sp)}}
                        else Box {
                            Icon(if(selected&&route=="Overview")Icons.Filled.Home else if(selected&&route=="Inbox")Icons.Filled.Inbox else icon,null,Modifier.size(23.dp))
                            if(route=="Inbox"&&unread) Box(Modifier.align(Alignment.TopEnd).size(7.dp).background(Color(0xFF3B7BFA),CircleShape))
                        }
                    }
                }
            }
        }
        PhoneGlass(Modifier.size(52.dp)) {IconButton(onClick=assistant) {Box(Modifier.semantics {contentDescription="Open assistant"}){PhoneAssistantMark()}}}
    }
}

internal enum class PhoneTaskFilter(val label:String) { RUNNING("In progress"),REVIEW("Needs review"),DONE("Done"),FAILED("Failed") }
internal fun phoneCurrentTaskFilter(state:AppUiState):PhoneTaskFilter?=when {
    state.pendingApproval!=null||state.changes.isNotEmpty()->PhoneTaskFilter.REVIEW
    state.isRunning||state.projectTerminalRunning||state.androidBuildRunning->PhoneTaskFilter.RUNNING
    state.taskFinishedAtMillis!=null&&state.liveProcess.any {it.title=="Task stopped"}->PhoneTaskFilter.FAILED
    state.taskFinishedAtMillis!=null->PhoneTaskFilter.DONE
    else->null
}
internal fun phoneGreeting(hour:Int,name:String):String {
    val salutation=when(hour){in 5..11->"Good morning";in 12..17->"Good afternoon";else->"Good evening"}
    return "$salutation${if(name.isBlank()) "" else ", $name"}."
}
@Composable internal fun PhoneStatusIcon(filter:PhoneTaskFilter) {
    val icon=when(filter){PhoneTaskFilter.RUNNING->Icons.Outlined.Autorenew;PhoneTaskFilter.REVIEW->Icons.Outlined.Feedback;PhoneTaskFilter.DONE->Icons.Outlined.CheckCircle;PhoneTaskFilter.FAILED->Icons.Outlined.Cancel}
    val color=when(filter){PhoneTaskFilter.RUNNING->MaterialTheme.colorScheme.onSurfaceVariant;PhoneTaskFilter.REVIEW->Color(0xFFEAC441);PhoneTaskFilter.DONE->Color(0xFF38AF7F);PhoneTaskFilter.FAILED->Color(0xFFDA555C)}
    if(filter==PhoneTaskFilter.RUNNING)Canvas(Modifier.size(16.dp)) {
        val radius=size.minDimension*.38f
        repeat(12){i->val angle=i*Math.PI/6;val unit=androidx.compose.ui.geometry.Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat());drawLine(color.copy(alpha=.2f+.8f*i/11),center+unit*(radius*.62f),center+unit*radius,strokeWidth=1.6.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)}
    } else Icon(icon,null,Modifier.size(16.dp),tint=color)
}
@Composable internal fun PhoneStatusBar(selected:PhoneTaskFilter,select:(PhoneTaskFilter)->Unit) {
    PhoneGlass(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=2.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            PhoneTaskFilter.entries.forEach {filter->
                val active=selected==filter
                Row(Modifier.weight(if(active)1.5f else 1f).heightIn(min=40.dp).clip(CircleShape).background(if(active)MaterialTheme.colorScheme.onSurface.copy(alpha=.11f)else Color.Transparent)
                    .selectable(active,role=Role.Tab,onClick={select(filter)}).semantics {contentDescription=filter.label},horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                    PhoneStatusIcon(filter)
                    if(active&&LocalDensity.current.fontScale<=1.3f)Text(filter.label,Modifier.padding(start=5.dp),fontSize=12.sp,maxLines=1)
                }
            }
        }
    }
}

@Composable internal fun PhoneHome(state:AppUiState,current:HistoryEntry?,filter:PhoneTaskFilter,search:()->Unit,create:()->Unit,filterAction:()->Unit,archive:()->Unit,connections:()->Unit,resume:()->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=17.dp,vertical=12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text(phoneGreeting(LocalTime.now().hour,state.githubLogin.orEmpty()),Modifier.weight(1f),fontSize=16.sp,lineHeight=23.sp,fontWeight=FontWeight.SemiBold)
                IconButton(onClick=search) {Icon(Icons.Outlined.Search,"Search",Modifier.size(25.dp))}
            }
            val line=MaterialTheme.colorScheme.outlineVariant
            Column(Modifier.padding(top=12.dp,bottom=14.dp).fillMaxWidth().heightIn(min=88.dp).drawBehind {drawRoundRect(line,cornerRadius=androidx.compose.ui.geometry.CornerRadius(17.dp.toPx()),style=Stroke(1.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(),4.dp.toPx()))))}
                .clip(RoundedCornerShape(18.dp)).clickable(onClick=connections).padding(10.dp),verticalArrangement=Arrangement.Bottom) {
                Row(Modifier.padding(top=22.dp,bottom=6.dp)) {
                    listOf(Icons.Outlined.Hub,Icons.Outlined.Code,Icons.Outlined.Folder).forEach {icon->
                        Surface(shape=CircleShape,color=MaterialTheme.colorScheme.surfaceVariant,border=BorderStroke(1.dp,line),modifier=Modifier.size(24.dp)) {Box(contentAlignment=Alignment.Center){Icon(icon,null,Modifier.size(17.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)}}
                    }
                }
                Text("Connect apps and services in Kage",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top=0.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(filter.label,Modifier.weight(1f),fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick=create) {Icon(Icons.Outlined.Add,"Create new",Modifier.size(21.dp))}
                IconButton(onClick=filterAction) {Icon(Icons.Outlined.FilterList,"Filter tasks",Modifier.size(22.dp))}
                IconButton(onClick=archive) {Icon(Icons.Outlined.Inventory2,"Archived tasks",Modifier.size(22.dp))}
            }
            if(phoneCurrentTaskFilter(state)==filter&&current!=null) PhoneTaskRow(current.title,filter,"",false,resume,{})
            else Column(Modifier.padding(top=8.dp,bottom=16.dp)) {
                Text(when(filter){PhoneTaskFilter.RUNNING->"No task is running";PhoneTaskFilter.REVIEW->"Nothing needs your review";PhoneTaskFilter.DONE->"No recorded completed task";PhoneTaskFilter.FAILED->"No recorded failed task"},fontSize=14.sp)
                TextButton(onClick=create){Text("Start a task")}
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun PhoneTaskRow(title:String,filter:PhoneTaskFilter?,time:String,unread:Boolean,open:()->Unit,actions:()->Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onClick=open,onLongClick=actions).heightIn(min=56.dp).padding(vertical=8.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if(unread)Box(Modifier.padding(top=7.dp).size(7.dp).background(Color(0xFF3B7BFA),CircleShape))
        Box(Modifier.padding(top=2.dp)){if(filter!=null)PhoneStatusIcon(filter)else Icon(Icons.Outlined.ChatBubbleOutline,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)}
        Text(title,Modifier.weight(1f),fontSize=13.sp,lineHeight=20.sp)
        if(time.isNotBlank())Text(time,Modifier.padding(top=3.dp),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
internal fun phoneRelativeTime(timestamp:Long,now:Long=System.currentTimeMillis()):String {
    val minutes=((now-timestamp).coerceAtLeast(0)/60000)
    return when {minutes<1->"now";minutes<60->"${minutes}m";minutes<1440->"${minutes/60}h";else->"${minutes/1440}d"}
}
@Composable internal fun PhoneTitle(title:String,actions:@Composable RowScope.()->Unit={}) {
    Box(Modifier.fillMaxWidth().heightIn(min=56.dp)) {
        Text(title,Modifier.testTag("phone-title-$title").align(Alignment.Center).padding(horizontal=80.dp,vertical=16.dp),fontWeight=FontWeight.SemiBold,fontSize=16.sp)
        Row(Modifier.align(Alignment.CenterEnd),content=actions)
    }
}

@Composable internal fun PhoneApps(projects:List<Project>,open:(Project)->Unit,create:()->Unit) {
    Column(Modifier.fillMaxSize()) {
        PhoneTitle("Apps")
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        if(projects.isEmpty())Column(Modifier.fillMaxWidth().clickable(onClick=create).semantics {contentDescription="Build an app"}.padding(horizontal=30.dp,vertical=28.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.GridView,null,Modifier.size(24.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("No apps yet",Modifier.padding(top=8.dp),fontSize=14.sp,fontWeight=FontWeight.SemiBold)
            Text("Ask Kage to build an app. Your project workspaces appear here.",Modifier.padding(top=3.dp),fontSize=12.sp,lineHeight=17.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        } else LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(projects,key={it.id}){project->Surface(onClick={open(project)},shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) {Icon(Icons.Outlined.Widgets,null);Column(Modifier.weight(1f).padding(horizontal=12.dp)){Text(project.name,fontSize=15.sp);Text(project.language,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)};Icon(Icons.Outlined.ChevronRight,null)}
            }}
            item {TextButton(onClick=create){Text("Create or import a project")}}
        }
    }
}

private data class PhoneSettingsItem(val label:String,val icon:ImageVector,val detail:String="",val route:String)
@Composable internal fun PhoneSettings(state:AppUiState,navigate:(String)->Unit,archive:()->Unit,signOut:()->Unit) {
    var confirmSignOut by remember {mutableStateOf(false)}
    val initial=state.githubLogin?.firstOrNull()?.uppercase()?:"K"
    LazyColumn(Modifier.fillMaxSize().testTag("phone-settings-list"),contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=20.dp)) {
        item {PhoneTitle("Settings")}
        item {
            Surface(onClick={navigate("Projects")},shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.padding(vertical=8.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Surface(shape=CircleShape,color=Color(0xFF3B7BFA),modifier=Modifier.size(42.dp)){Box(contentAlignment=Alignment.Center){Text(initial,fontSize=20.sp,color=Color.White)}}
                    Text(state.githubLogin?:"Local workspace",Modifier.weight(1f).padding(horizontal=12.dp),fontSize=13.sp,fontWeight=FontWeight.SemiBold);Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {PhoneSettingsGroup("",listOf(PhoneSettingsItem("Workspace",Icons.Outlined.Business,state.activeProject?.name?:"Projects","Projects")),navigate)}
        item {PhoneSettingsGroup("Kage",listOf(PhoneSettingsItem("Drive and System Files",Icons.Outlined.Description,route="Drive"),PhoneSettingsItem("Plugins",Icons.Outlined.Extension,route="Plugins")),navigate)}
        item {PhoneSettingsGroup("Preferences",listOf(PhoneSettingsItem("Router settings",Icons.Outlined.AutoAwesome,route="Settings detail:Connections"),PhoneSettingsItem("Language",Icons.Outlined.Language,state.languageCode,"Settings detail:Appearance"),PhoneSettingsItem("Theme",Icons.Outlined.Contrast,state.themeMode.name.lowercase().replaceFirstChar{it.uppercase()},"Settings detail:Appearance"),PhoneSettingsItem("Usage & context",Icons.Outlined.Info,route="Activity")),navigate)}
        item {PhoneSettingsGroup("Work",listOf(PhoneSettingsItem("Routines",Icons.Outlined.AutoAwesome,route="Automation"),PhoneSettingsItem("Channels & integrations",Icons.Outlined.Link,route="Connections"),PhoneSettingsItem("Projects & prompt library",Icons.Outlined.Label,route="Library"),PhoneSettingsItem("Models",Icons.Outlined.Memory,route="Agents"),PhoneSettingsItem("NEX collections",Icons.Outlined.Inventory2,route="NEX")),navigate)}
        item {PhoneSettingsGroup("System",listOf(PhoneSettingsItem("Voice settings",Icons.Outlined.Mic,route="Settings detail:Device & Worker"),PhoneSettingsItem("About & updates",Icons.Outlined.Info,BuildConfig.VERSION_NAME,"Settings detail:About"),PhoneSettingsItem("Runtime & recovery",Icons.Outlined.Build,route="Settings detail:Device & Worker")),navigate)}
        item {PhoneSettingsGroup("Archived",listOf(PhoneSettingsItem("Archived tasks",Icons.Outlined.Inventory2,route="Archived"))){archive()}}
        item {PhoneSettingsGroup("Advanced",listOf(PhoneSettingsItem("Router API keys",Icons.Outlined.Key,route="Settings detail:Connections"),PhoneSettingsItem("Devices",Icons.Outlined.Devices,route="Cloud PC"),PhoneSettingsItem("Compute resources",Icons.Outlined.Storage,route="Settings detail:Device & Worker")),navigate)}
        if(state.githubLogin!=null)item {Surface(onClick={confirmSignOut=true},shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.padding(top=16.dp)) {Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){Icon(Icons.Outlined.Logout,null,tint=Color(0xFFF07569));Text("Sign out of GitHub",color=Color(0xFFF07569),fontSize=14.sp)}}}
    }
    if(confirmSignOut)AlertDialog(onDismissRequest={confirmSignOut=false},title={Text("Sign out of GitHub?")},text={Text("Local projects and conversations stay on this device.")},confirmButton={TextButton(onClick={confirmSignOut=false;signOut()}){Text("Sign out")}},dismissButton={TextButton(onClick={confirmSignOut=false}){Text("Cancel")}})
}
@Composable private fun PhoneSettingsGroup(title:String,rows:List<PhoneSettingsItem>,navigate:(String)->Unit) {
    Column(Modifier.padding(top=if(title.isBlank())12.dp else 20.dp)) {
        if(title.isNotBlank()) Text(title,Modifier.padding(start=3.dp,bottom=7.dp).semantics{heading()},fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceVariant) {Column {
            rows.forEachIndexed {i,row->
                Row(Modifier.fillMaxWidth().clickable{navigate(row.route)}.heightIn(min=46.dp).padding(horizontal=13.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Icon(row.icon,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(row.label,Modifier.weight(1f),fontSize=13.sp,lineHeight=19.sp)
                    if(row.detail.isNotBlank())Text(row.detail,Modifier.widthIn(max=120.dp),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.ChevronRight,null,Modifier.size(15.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(i<rows.lastIndex)HorizontalDivider(color=MaterialTheme.colorScheme.background.copy(alpha=.5f))
            }
        }}
    }
}

internal fun phoneHistoryDateLabel(timestamp:Long,now:Long=System.currentTimeMillis()):String {
    val zone=java.time.ZoneId.systemDefault()
    val date=java.time.Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    val today=java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when(date){today->"Today";today.minusDays(1)->"Yesterday";else->date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy"))}
}
