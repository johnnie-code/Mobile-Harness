package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.jarves.mh.runtime.*
import kotlinx.coroutines.launch

@Composable internal fun ParallelTaskBoard(state: AppUiState, model: MainViewModel, onDismiss: ()->Unit, onReport: ()->Unit, onTerminal: ()->Unit) {
    val context=LocalContext.current
    val controller=remember {ParallelRunController.get(context)}
    val run by controller.state.collectAsState()
    val review by controller.reviewState.collectAsState()
    var error by remember {mutableStateOf("")}
    val scope=rememberCoroutineScope()
    KageSheet(onDismiss=onDismiss) {
        ParallelBoardContent(run,review,state.activeProject?.name.orEmpty(),
            canStart=state.activeProject!=null && !state.isRunning && !state.repositoryContext.busy,
            onStart={error=model.startParallelRun(it).orEmpty()},
            onStop=model::stopParallelTask,
            onAnswer=model::answerParallelPermission,
            onReview={task,action -> error=model.reviewParallelTask(task,action).orEmpty()},
            onReport={val failure=model.reportParallelRun();error=failure.orEmpty();if(failure==null)onReport()},
            onTaskTerminal={task -> if(model.openParallelTaskTerminal(task))onTerminal() else error="Stop all tasks and finish the current run before inspecting this worktree in the terminal."},
            onSource={if(!model.openParallelSource())error="Finish the active run and save file edits before opening the source project."},
            onTerminal={if(model.openParallelSource()) {model.openProjectTerminal();onTerminal()} else error="Finish the active run and save file edits before opening the source terminal."},
            onRecover={scope.launch {error=controller.archiveUnreadableReport().orEmpty()}},error=error)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ParallelBoardContent(
    run: ParallelRunSnapshot,review: ParallelReviewState,projectName: String,canStart: Boolean,
    onStart: (List<String>)->Unit,onStop: (String?)->Unit,
    onAnswer: (String,String,String,Boolean)->Unit,onReview: (String,ParallelReviewAction)->Unit,
    onReport: ()->Unit,onSource: ()->Unit,onTerminal: ()->Unit,onTaskTerminal: (String)->Unit,onRecover: ()->Unit={},error: String="",
) {
    var first by rememberSaveable {mutableStateOf("")};var second by rememberSaveable {mutableStateOf("")}
    var third by rememberSaveable {mutableStateOf("")};var thirdEnabled by rememberSaveable {mutableStateOf(false)}
    var confirmStart by remember {mutableStateOf(false)}
    var confirmRecovery by remember {mutableStateOf(false)}
    var confirmCommit by remember {mutableStateOf<String?>(null)}
    var inspect by remember {mutableStateOf<String?>(null)}
    val clipboard=LocalClipboardManager.current
    Column(verticalArrangement=Arrangement.spacedBy(KageSpace.sm)) {
    WorkbenchHeading("Agent workspace", "Separate tasks. One goal.", "Independent agents work in separate Git worktrees. Review each report before merging.")
    Text("Independent MiMo Code agents work in separate Git worktrees. You review and merge each report. The source project is never merged automatically.",style=MaterialTheme.typography.bodyMedium)
    if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
    if(run.error.isNotBlank())SettingsSection("Run needs attention","Your worktrees are retained.") {
        Text(run.error,style=MaterialTheme.typography.bodySmall)
        if(run.error.startsWith("Couldn’t read the saved"))TextButton(enabled=!review.busy,onClick={confirmRecovery=true},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Archive unreadable report")}
        TextButton(onClick=onTerminal,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open source terminal")}
    }
    if(run.tasks.isNotEmpty()) {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
            if(run.active)OutlinedButton(onClick={onStop(null)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Stop all")}
            else Button(onClick=onReport,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Send reports to parent chat")}
            TextButton(onClick=onSource,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open source project")}
            TextButton(onClick=onTerminal,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Source terminal")}
        }
        run.tasks.forEachIndexed {index,task ->
            var expanded by rememberSaveable(task.id) {mutableStateOf(false)}
            var diagnostic by remember(task.id) {mutableStateOf(false)}
            SettingsSection("Task ${index+1}",task.prompt) {
                Text("● ${parallelStatusLabel(task.status)}",style=MaterialTheme.typography.labelLarge,
                    color=if(task.status in setOf(ParallelTaskStatus.FAILED,ParallelTaskStatus.INTERRUPTED))MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(task.detail,style=MaterialTheme.typography.bodySmall)
                if(task.status in setOf(ParallelTaskStatus.PREPARING,ParallelTaskStatus.RUNNING,ParallelTaskStatus.STOPPING))LinearProgressIndicator(Modifier.fillMaxWidth())
                task.tree?.let {tree ->
                    Text(tree.branch,style=MaterialTheme.typography.bodySmall)
                    SelectionContainer {Text(tree.path.path,style=MaterialTheme.typography.bodySmall)}
                    if(!run.active)TextButton(onClick={onTaskTerminal(task.id)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open task terminal")}
                }
                if(task.output.isNotBlank()) {
                    Text("Latest streamed output · up to 64,000 characters retained",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer {Text(if(expanded)task.output else task.output.takeLast(2_000),style=MaterialTheme.typography.bodyMedium)}
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
                        if(task.output.length>2_000)TextButton(onClick={expanded=!expanded},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(expanded)"Collapse report" else "Show retained output")}
                        TextButton(onClick={clipboard.setText(AnnotatedString(task.output))},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Copy report")}
                    }
                } else if(!run.active)Text("No assistant report was received. Review the task state and retained files.",style=MaterialTheme.typography.bodySmall)
                task.permissions.forEach {request ->
                    SettingsSection("Permission needed · ${request.toolName}",request.explanation) {
                        if(request.affectedPaths.isNotEmpty())SelectionContainer {Text(request.affectedPaths.joinToString("\n"),style=MaterialTheme.typography.bodySmall)}
                        request.commandPreview?.let {SelectionContainer {Text(it,style=MaterialTheme.typography.bodySmall)}}
                        val replying=request.approvalId in task.replying
                        if(replying)Text("Sending your decision…",style=MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
                            Button(enabled=!replying && task.status==ParallelTaskStatus.WAITING,onClick={onAnswer(task.id,request.sessionId,request.approvalId,true)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Allow once")}
                            OutlinedButton(enabled=!replying && task.status==ParallelTaskStatus.WAITING,onClick={onAnswer(task.id,request.sessionId,request.approvalId,false)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Deny")}
                        }
                    }
                }
                if(task.error.isNotBlank()) {
                    Text("Task needs attention. Review its report and retained files before retrying in a new worktree.",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
                    TextButton(onClick={diagnostic=!diagnostic},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(diagnostic)"Hide details" else "Show details")}
                    if(diagnostic)SelectionContainer {Text(task.error,style=MaterialTheme.typography.bodySmall)}
                }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
                    if(run.active && task.status !in setOf(ParallelTaskStatus.COMPLETED,ParallelTaskStatus.FAILED,ParallelTaskStatus.CANCELLED,ParallelTaskStatus.INTERRUPTED))
                        OutlinedButton(onClick={onStop(task.id)},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(task.status==ParallelTaskStatus.STOPPING)"Try stop again" else "Stop task")}
                    if(task.tree!=null && !run.active) {
                        OutlinedButton(enabled=!review.busy,onClick={inspect=task.id;onReview(task.id,ParallelReviewAction.DIFF)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Review changes")}
                        if(review.mergeTaskId==null) {
                            TextButton(enabled=!review.busy,onClick={confirmCommit=task.id},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Commit task files")}
                            TextButton(enabled=!review.busy,onClick={inspect=task.id;onReview(task.id,ParallelReviewAction.PREPARE_MERGE)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Prepare merge")}
                        }
                    }
                }
                if(review.mergeTaskId==task.id) {
                    Text("Merge pending in the source project. Review the changes and resolve/stage any conflicts in its terminal before finishing.",style=MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(KageSpace.xs)) {
                        Button(enabled=!review.busy,onClick={inspect=task.id;onReview(task.id,ParallelReviewAction.FINISH_MERGE)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Finish merge")}
                        OutlinedButton(enabled=!review.busy,onClick={inspect=task.id;onReview(task.id,ParallelReviewAction.ABORT_MERGE)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Abort merge")}
                    }
                }
            }
        }
    } else if(!run.active)KageEmptyState("Separate tasks, shared goal","Add two or three independent tasks below. Every task starts from the same clean Git revision.")
    if(!run.active)SettingsSection("Start in ${projectName.ifBlank {"a project"}}","Uses MiMo Code’s selected model and your provider account. Concurrent tasks consume that account’s resources. Git commits use the repository’s configured identity.") {
        Text("Save and commit source changes before starting. Retained worktrees are not deleted.",style=MaterialTheme.typography.bodySmall)
        Text("First-time parallel-task setup is unavailable in this version. Previously configured runs can still be used.",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(first,{first=it},label={Text("Task 1")},modifier=Modifier.fillMaxWidth(),isError=first.length>32_000)
        OutlinedTextField(second,{second=it},label={Text("Task 2")},modifier=Modifier.fillMaxWidth(),isError=second.length>32_000)
        if(thirdEnabled)OutlinedTextField(third,{third=it},label={Text("Task 3")},modifier=Modifier.fillMaxWidth(),isError=third.length>32_000)
        TextButton(onClick={thirdEnabled=!thirdEnabled},modifier=Modifier.heightIn(min=KageSize.control)) {Text(if(thirdEnabled)"Remove third task" else "Add third task")}
        val prompts=listOf(first,second)+if(thirdEnabled)listOf(third) else emptyList()
        Button(onClick={if(run.tasks.isEmpty())onStart(prompts) else confirmStart=true},
            enabled=canStart && !review.busy && review.mergeTaskId==null && prompts.all {it.isNotBlank() && it.length<=32_000} && prompts.sumOf {it.length}<=64_000,
            modifier=Modifier.fillMaxWidth().heightIn(min=KageSize.control)) {Text("Start parallel tasks")}
        if(!canStart)Text("Open a project and finish the active run before starting.",style=MaterialTheme.typography.bodySmall)
    }
    if(confirmRecovery)AlertDialog(onDismissRequest={confirmRecovery=false},title={Text("Archive the unreadable report?")},text={Text("A private copy of the journal and its recovery metadata will be retained. The board resets so you can start again. No worktree or branch is removed; finish any pending source merge in the terminal first.")},
        confirmButton={TextButton(onClick={confirmRecovery=false;onRecover()},modifier=Modifier.heightIn(min=KageSize.control)){Text("Archive and reset board")}},
        dismissButton={TextButton(onClick={confirmRecovery=false},modifier=Modifier.heightIn(min=KageSize.control)){Text("Keep report")}})
    if(confirmStart)AlertDialog(onDismissRequest={confirmStart=false},title={Text("Start a new run?")},text={Text("The latest board will show the new run. This report is archived locally; all existing task branches and worktrees are retained.")},
        confirmButton={TextButton(onClick={confirmStart=false;onStart(listOf(first,second)+if(thirdEnabled)listOf(third) else emptyList())},modifier=Modifier.heightIn(min=KageSize.control)){Text("Start new run")}},
        dismissButton={TextButton(onClick={confirmStart=false},modifier=Modifier.heightIn(min=KageSize.control)){Text("Keep reviewing")}})
    confirmCommit?.let {task -> AlertDialog(onDismissRequest={confirmCommit=null},title={Text("Commit all task files?")},text={Text("This stages and commits every changed and untracked file in this task’s worktree, including new or binary files. Review changes and inspect omitted files in the terminal first. The source project is unchanged.")},
        confirmButton={TextButton(onClick={confirmCommit=null;inspect=task;onReview(task,ParallelReviewAction.COMMIT)},modifier=Modifier.heightIn(min=KageSize.control)){Text("Commit task files")}},
        dismissButton={TextButton(onClick={confirmCommit=null},modifier=Modifier.heightIn(min=KageSize.control)){Text("Keep reviewing")}}) }
    inspect?.let {task -> KageSheet(onDismiss={inspect=null}) {
        Text("Task review",style=MaterialTheme.typography.titleLarge)
        if(review.busy) {Text(review.operation);LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(review.taskId==task) {
            if(review.error.isNotBlank())Text(review.error,color=MaterialTheme.colorScheme.error)
            if(review.detail.isNotBlank()) {
                SelectionContainer {Text(review.detail.take(32_000),style=MaterialTheme.typography.bodySmall)}
                if(review.detail.length>32_000)Text("Preview limited to 32,000 characters. Copy details or open the task terminal to inspect the rest.",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={clipboard.setText(AnnotatedString(review.detail))},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Copy review details")}
            }
        }
        TextButton(onClick=onTerminal,modifier=Modifier.heightIn(min=KageSize.control)) {Text("Open source terminal")}
        TextButton(enabled=!review.busy,onClick={onReview(task,ParallelReviewAction.DIFF)},modifier=Modifier.heightIn(min=KageSize.control)) {Text("Refresh changes")}
    }}
    }
}

internal fun parallelStatusLabel(status: ParallelTaskStatus): String=when(status) {
    ParallelTaskStatus.PREPARING->"Preparing";ParallelTaskStatus.RUNNING->"Running";ParallelTaskStatus.WAITING->"Waiting on you"
    ParallelTaskStatus.STOPPING->"Stopping";ParallelTaskStatus.COMPLETED->"Report ready";ParallelTaskStatus.FAILED->"Failed"
    ParallelTaskStatus.CANCELLED->"Stopped";ParallelTaskStatus.INTERRUPTED->"Interrupted"
}
