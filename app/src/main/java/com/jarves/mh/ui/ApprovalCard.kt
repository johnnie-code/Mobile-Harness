package com.jarves.mh.ui

import com.jarves.mh.ui.WorkbenchCard as Card

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.jarves.mh.model.ToolRequest

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ApprovalCard(request: ToolRequest,onApproval:(ToolRequest,Boolean)->Unit) {
    val navigation=LocalKageNavigation.current
    Card(colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(KageSpace.md),verticalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
            Text("Permission required · ${request.toolName}",style=MaterialTheme.typography.titleMedium)
            Text(request.explanation)
            request.affectedPaths.forEach {Text(it,style=MaterialTheme.typography.bodySmall)}
            request.commandPreview?.takeIf {it!=request.explanation}?.let {Text(it,style=MaterialTheme.typography.bodySmall)}
            if(request.sessionGrantKey!=null)Text(request.sessionGrantExplanation ?: "Allow for this run repeats approval only for this exact tool and input. Changed arguments ask again; grants expire when the run ends.",style=MaterialTheme.typography.bodySmall)
            navigation.approvalError?.let {Text(it,color=MaterialTheme.colorScheme.error)}
            if(navigation.approvalBusy)Text("Sending your decision…",style=MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
                OutlinedButton(onClick={onApproval(request,false)},enabled=!navigation.approvalBusy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Deny")}
                Button(onClick={onApproval(request,true)},enabled=!navigation.approvalBusy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Allow once")}
                if(request.sessionGrantKey!=null)TextButton(onClick={navigation.approveSession(request)},enabled=!navigation.approvalBusy,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Allow for this run")}
            }
        }
    }
}
