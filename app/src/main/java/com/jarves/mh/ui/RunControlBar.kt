package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RunControlBar(paused:Boolean,busy:Boolean,error:String?,pause:(Boolean)->Unit,stop:()->Unit,clearError:()->Unit) {
    var explain by remember {mutableStateOf(false)}
    Column(Modifier.fillMaxWidth()) {
        Text(if(paused) "Local worker paused" else "Working",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
            TextButton(onClick={if(paused)pause(false) else explain=true},enabled=!busy,modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(busy) "Signalling worker…" else if(paused) "Continue worker" else "Pause worker")}
            TextButton(onClick=stop,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Stop")}
        }
    }
    if(explain || error!=null) KageSheet(onDismiss={explain=false;clearError()}) {
        Text("Pause local worker",style=MaterialTheme.typography.titleLarge)
        Text("Pauses this run’s phone process group. This does not pause remote model generation, billing or provider timeouts. Already buffered output may still appear. Stop ends the run; queue a correction and choose Steer to interrupt and start that correction.")
        if(error!=null) Text(error,color=MaterialTheme.colorScheme.error)
        if(error==null) FilledTonalButton(onClick={explain=false;pause(true)},enabled=!busy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Pause local worker")}
        else TextButton(onClick={clearError();pause(!paused)},enabled=!busy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Retry")}
        TextButton(onClick={explain=false;clearError()},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Close")}
    }
}
