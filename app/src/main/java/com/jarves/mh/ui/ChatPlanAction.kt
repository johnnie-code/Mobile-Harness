package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.jarves.mh.plans.*

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ChatPlanAction(project: String, chat: String) {
    if(project.isBlank() || chat.isBlank()) return
    val context=LocalContext.current
    val store=remember(context) {ChatPlanStore(context)}
    var open by remember(project,chat) {mutableStateOf(false)}
    var saved by remember(project,chat) {mutableStateOf(ChatPlan())}
    var draft by remember(project,chat) {mutableStateOf(ChatPlan())}
    var error by remember(project,chat) {mutableStateOf("")}
    var loaded by remember(project,chat) {mutableStateOf(false)}
    var pasted by remember(project,chat) {mutableStateOf("")}
    var adding by remember(project,chat) {mutableStateOf("")}
    fun load() {runCatching {store.load(project,chat)}.onSuccess {saved=it;draft=it;loaded=true;error=""}.onFailure {loaded=false;error="Couldn’t read the saved plan. Retry loading before editing; your saved checklist has not been replaced."}}
    fun save(plan: ChatPlan) {runCatching {store.save(project,chat,plan)}.onSuccess {saved=plan;draft=plan;error=""}.onFailure {error="Couldn’t save the plan. Check available storage, then retry Save plan. Your edits remain here."}}
    TextButton(onClick={load();open=true},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Plan")}
    if(open) KageSheet(onDismiss={open=false}) {
        Text("Chat plan",style=MaterialTheme.typography.titleLarge)
        Text(if(draft.approved) "Approved · ${draft.steps.count {it.complete}} of ${draft.steps.size} marked complete" else "Draft · approval required",style=MaterialTheme.typography.titleMedium)
        Text("Saved steps are included on the next app-managed turn. Draft mode asks the agent to plan before editing; it does not enforce a read-only sandbox. Checkmarks are yours to maintain. Changing any step or checkmark requires approval again. Unsaved edits are discarded when this sheet is reopened.",style=MaterialTheme.typography.bodySmall)
        if(error.isNotEmpty()) {Text(error,color=MaterialTheme.colorScheme.error);TextButton(onClick={load()},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Retry loading saved plan")}}
        if(loaded) {
            if(draft.steps.isEmpty()) KageEmptyState("No plan yet","Add a step or paste the agent’s Markdown checklist below.")
            draft.steps.forEachIndexed {index,step ->
                Row(Modifier.fillMaxWidth()) {
                    Checkbox(step.complete,{checked->draft=draft.edit(draft.steps.toMutableList().also {it[index]=step.copy(complete=checked)})},modifier=Modifier.sizeIn(minWidth=KageSize.control,minHeight=KageSize.control).semantics {contentDescription="Mark step ${index+1} complete"})
                    OutlinedTextField(step.text,{text->draft=draft.edit(draft.steps.toMutableList().also {it[index]=step.copy(text=text.take(1000))})},label={Text("Step ${index+1}")},modifier=Modifier.weight(1f))
                }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
                    TextButton(enabled=index>0,onClick={val rows=draft.steps.toMutableList();rows.add(index-1,rows.removeAt(index));draft=draft.edit(rows)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Move up ${index+1}")}
                    TextButton(onClick={draft=draft.edit(draft.steps.filterIndexed {i,_->i!=index})},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Remove ${index+1}")}
                }
            }
            OutlinedTextField(adding,{adding=it.take(1000)},label={Text("New step")},modifier=Modifier.fillMaxWidth())
            TextButton(enabled=adding.isNotBlank() && draft.steps.size<100,onClick={draft=draft.edit(draft.steps+PlanStep(adding.trim()));adding=""},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Add step")}
            OutlinedTextField(pasted,{pasted=it.take(110000)},label={Text("Paste Markdown checklist")},supportingText={Text("One - [ ] step per line. Import replaces the draft and requires review.")},modifier=Modifier.fillMaxWidth())
            TextButton(enabled=pasted.isNotBlank(),onClick={runCatching {ChatPlan.fromMarkdown(pasted)}.onSuccess {draft=it;pasted="";error=""}.onFailure {error="Use - [ ] or - [x] steps, up to 100 steps of 1,000 characters each. Edit the pasted text and retry Import checklist."}},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Import checklist")}
            FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
                Button(enabled=draft!=saved && draft.steps.all {it.text.isNotBlank()},onClick={save(draft)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Save plan")}
                OutlinedButton(enabled=draft==saved && draft.steps.isNotEmpty() && !draft.approved,onClick={save(draft.approve())},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Approve saved plan")}
                TextButton(enabled=draft.approved,onClick={save(draft.copy(approved=false))},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Return to draft")}
            }
            Text("Approval saves context; it does not send a prompt or start work. Return to chat and send your request.",style=MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick={open=false},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Back to chat")}
    }
}
