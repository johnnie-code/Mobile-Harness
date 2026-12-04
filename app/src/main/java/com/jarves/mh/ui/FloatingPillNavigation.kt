package com.jarves.mh.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarves.mh.pocketforge.DeviceHub

data class PillDestination(val label: String, val icon: ImageVector)

/** Scaffold measures the entire detached bar, reserving its height and gesture inset. */
@Composable
fun FloatingPillNavigation(items: List<PillDestination>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val motion = motionEnabled()
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=12.dp,vertical=8.dp),contentAlignment=Alignment.Center) {
        Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.surfaceContainerLow,
            border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),modifier=Modifier.widthIn(max=640.dp)) {
            Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).selectableGroup().padding(6.dp)) {
                items.forEachIndexed { index,item ->
                    val selected=index==selectedIndex
                    val color by animateColorAsState(if(selected)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,tween(if(motion)180 else 0),label="Navigation tint")
                    Surface(color=if(selected)MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,shape=MaterialTheme.shapes.medium) {
                        Column(Modifier.widthIn(min=80.dp,max=128.dp).width(if(density.fontScale>1.3f)112.dp else 80.dp).heightIn(min=72.dp)
                            .selectable(selected,role=Role.Tab,onClick={if(!selected){haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove);onSelect(index)}})
                            .padding(horizontal=8.dp,vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Icon(item.icon,null,Modifier.size(22.dp),tint=color)
                            Text(item.label,style=MaterialTheme.typography.labelMedium,color=color,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDestination(title: String, section: String) {
    val snackbar = remember { SnackbarHostState() }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, topBar = { TopAppBar(title = { Text(title, style = MaterialTheme.typography.headlineMedium) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            DeviceHub(destination = section, snackbarHostState = snackbar)
        }
    }
}

@Composable
fun HarnessEmptyState(icon: ImageVector, explanation: String, action: String, onAction: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f)), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Text(explanation, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}
