package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.jarves.mh.ui.theme.AppThemeMode
import com.jarves.mh.ui.theme.PocketTheme

object KageSpace { val xxs=4.dp;val xs=8.dp;val sm=12.dp;val md=16.dp;val lg=24.dp;val xl=32.dp }
object KageRadius { val small=12.dp;val card=20.dp;val sheet=24.dp;val brand=14.dp;val badge=6.dp }
object KageSize { val border=1.dp;val control=48.dp;val mark=48.dp;val icon=20.dp;val row=72.dp;val dot=5.dp;val badgeInset=3.dp }
@Composable fun KageTheme(mode:AppThemeMode=AppThemeMode.SYSTEM,content:@Composable () ->Unit)=PocketTheme(mode,content)
@Composable fun KageCard(modifier:Modifier=Modifier,content:@Composable ColumnScope.() ->Unit) {
    Surface(modifier,shape=RoundedCornerShape(KageRadius.card),color=MaterialTheme.colorScheme.surfaceContainerLow,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(KageSpace.sm),content=content)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun KageTopBar(title:String,navigation:@Composable () ->Unit={},actions:@Composable RowScope.() ->Unit={}) {
    TopAppBar(title={Text(title,maxLines=1,overflow=TextOverflow.Ellipsis)},navigationIcon=navigation,actions=actions)
}
@Composable fun KageChip(text:String,color:Color=MaterialTheme.colorScheme.primary) {
    Surface(color=color.copy(alpha=.12f),shape=CircleShape) { Row(Modifier.padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(color,CircleShape));Text(text,style=MaterialTheme.typography.labelSmall,color=color)
    } }
}
@Composable fun KageListItem(title:String,subtitle:String="",icon:ImageVector=Icons.Default.ChatBubbleOutline,selected:Boolean=false,onClick:()->Unit,maxTitleLines:Int=3,leading:(@Composable () -> Unit)?=null,enabled:Boolean=true,maxSubtitleLines:Int=3,trailing:@Composable () ->Unit={}) {
    Surface(onClick=onClick,enabled=enabled,color=if(selected)MaterialTheme.colorScheme.primary.copy(alpha=.10f) else Color.Transparent,shape=RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=64.dp).padding(horizontal=12.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(leading!=null)leading() else Surface(shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.primary.copy(alpha=.09f)) {Icon(icon,null,Modifier.padding(10.dp).size(20.dp),tint=MaterialTheme.colorScheme.primary)}
            Column(Modifier.weight(1f)) {Text(title,maxLines=maxTitleLines,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal)
                if(subtitle.isNotBlank())Text(subtitle,maxLines=maxSubtitleLines,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            };trailing()
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun KageSheet(onDismiss:()->Unit,content:@Composable ColumnScope.() ->Unit) { ModalBottomSheet(onDismissRequest=onDismiss,shape=RoundedCornerShape(topStart=24.dp,topEnd=24.dp)) {Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal=KageSpace.md).navigationBarsPadding().padding(bottom=KageSpace.md),content=content)} }
@Composable fun KageEmptyState(title:String,body:String,icon:ImageVector=Icons.Default.ChatBubbleOutline) {Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {Icon(icon,null,Modifier.size(40.dp),tint=MaterialTheme.colorScheme.primary);Text(title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics {heading()});Text(body,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)} }
@Composable fun KageSkeleton(modifier:Modifier=Modifier) {Box(modifier.height(20.dp).background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(8.dp)))}
@Composable fun KageSnackbar(host:SnackbarHostState) {SnackbarHost(host)}
@Composable fun KageAgentMark(id:String,size:Int=36) {val(mark,color)=agentMark(id);Surface(shape=RoundedCornerShape(12.dp),color=color.copy(alpha=.13f)) {Box(Modifier.size(size.dp),contentAlignment=Alignment.Center) {Text(mark,color=MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelLarge)}}}
@Composable fun KageComposerAgent(name:String,id:String,running:Boolean,onClick:()->Unit,status:String="Ready") {
    Row(Modifier.padding(start=12.dp,top=8.dp,bottom=2.dp)) {
        Surface(onClick=onClick,enabled=!running,shape=CircleShape,color=MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.heightIn(min=48.dp).padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                KageAgentMark(id,28);Column(Modifier.weight(1f,fill=false)) {Text(name,style=MaterialTheme.typography.labelLarge);Text(status,style=MaterialTheme.typography.labelSmall)};Box(Modifier.size(6.dp).background(if(status=="Ready")MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,CircleShape));Icon(Icons.Default.ExpandMore,"Switch agent",Modifier.size(18.dp))
            }
        }
    }
}
@Composable fun KageChatGreeting(name:String,id:String,onSuggestion:(String)->Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("NEW REQUEST",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
        Text("Describe the outcome.\nBuild it together.",style=MaterialTheme.typography.headlineLarge)
        Text("Build something with $name",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        listOf("Help me plan a new app","Explore this project","Find and fix a bug","Explain how this code works").chunked(2).forEach {row ->
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {row.forEach {suggestion ->
                OutlinedButton(onClick={onSuggestion(suggestion)},modifier=Modifier.weight(1f).heightIn(min=64.dp),shape=RoundedCornerShape(8.dp)) {Text(suggestion)}
            }}
        }
    }
}

@Composable fun KageChatBubble(active:Boolean,onClick:()->Unit) {
    val interaction=remember {MutableInteractionSource()};val pressed by interaction.collectIsPressedAsState();val motion=motionEnabled();val scale by animateFloatAsState(if(pressed && motion).93f else 1f,tween(if(motion) 180 else 0),label="Chat press")
    val haptics=LocalHapticFeedback.current
    Surface(modifier=Modifier.size(56.dp).scale(scale),shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.primary,shadowElevation=8.dp) {
        Box(Modifier.fillMaxSize().clickable(interactionSource=interaction,indication=androidx.compose.material3.ripple(),onClick={haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove);onClick()}),contentAlignment=Alignment.Center) {
            Icon(Icons.Default.ChatBubble,"Chat",tint=MaterialTheme.colorScheme.onPrimary)
            if(active)Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(7.dp).background(MaterialTheme.colorScheme.onPrimary,CircleShape))
        }
    }
}

@Composable fun KageOfflineBanner() {
    val context=androidx.compose.ui.platform.LocalContext.current
    var online by remember {mutableStateOf(true)}
    DisposableEffect(context) {
        val manager=context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        fun refresh() {
            if(manager!=null)online=manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
        val callback=object:android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network:android.net.Network)=refresh()
            override fun onLost(network:android.net.Network)=refresh()
            override fun onCapabilitiesChanged(network:android.net.Network,capabilities:android.net.NetworkCapabilities)=refresh()
        }
        refresh()
        runCatching {manager?.registerDefaultNetworkCallback(callback)}
        onDispose {runCatching {manager?.unregisterNetworkCallback(callback)}}
    }
    if(!online)Surface(color=MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.WifiOff,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Offline · agent replies and Cloud PC need a connection",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
