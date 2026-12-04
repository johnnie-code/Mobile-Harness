package com.jarves.mh.runtime

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProviderKind
import com.jarves.mh.model.ProviderProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.UUID

/** Service-owned execution; Compose only observes state and sends explicit actions. */
internal class ParallelRunController internal constructor(
    private val context: Context,
    private val engineFor: ((Project)->ParallelRunEngine)?=null,
    private val worktreesFor: ((Project)->WorktreeActions)?=null,
) {
    private val trees=File(context.filesDir,"workspaces/parallel")
    private val store=ParallelRunStore(File(context.filesDir,"parallel-run/report.json"),trees)
    private val mutable=MutableStateFlow(store.load())
    val state=mutable.asStateFlow()
    private var journalUnreadable=mutable.value.error.startsWith("Couldn’t read the saved")
    private val meta=context.getSharedPreferences("parallel-run",Context.MODE_PRIVATE)
    val sourceProjectId get()=if(meta.getString("run",null)==mutable.value.id)meta.getString("project",null) else null
    val parentChatId get()=if(meta.getString("run",null)==mutable.value.id)meta.getString("chat",null) else null
    private val reviewMutable=MutableStateFlow(ParallelReviewState(mergeTaskId=meta.getString("merge-task",null)))
    val reviewState=reviewMutable.asStateFlow()
    private val reviewLock=kotlinx.coroutines.sync.Mutex()
    private var engine: ParallelRunEngine?=null
    private var pending: Request?=null
    private var runningJob: Job?=null
    private var observer: Job?=null
    private data class Request(val id: String,val project: Project,val prompts: List<String>)
    @Synchronized fun start(project: Project, chat: String?, prompts: List<String>) {
        check(pending==null && runningJob?.isActive!=true && !mutable.value.active) {"A parallel run is already active."}
        check(!journalUnreadable) {"Review the unreadable saved report in the project terminal before starting another run."}
        require(prompts.size in 2..3 && prompts.all {it.isNotBlank() && it.length<=32_000} && prompts.sumOf {it.length}<=64_000)
        check(reviewMutable.value.mergeTaskId==null && !reviewMutable.value.busy) {"Finish or abort the pending merge before starting another run."}
        if(mutable.value.id.isNotBlank()) {
            val archive=File(context.filesDir,"parallel-run/history/${mutable.value.id}").apply {mkdirs()}
            val old=File(context.filesDir,"parallel-run/report.json")
            if(old.isFile)old.copyTo(File(archive,"report.json"),overwrite=true)
            File(archive,"source.txt").writeText("Project: ${sourceProjectId.orEmpty()}\nChat: ${parentChatId.orEmpty()}\n")
        }
        val id=UUID.randomUUID().toString()
        val preparing=ParallelRunSnapshot(id,active=true)
        // Replace the journal before its metadata: a crash can leave an empty interrupted run,
        // never pair an old completed worktree with a different source project/chat.
        store.save(preparing)
        mutable.value=preparing
        reviewMutable.value=ParallelReviewState()
        try {
            check(meta.edit().putString("run",id).putString("project",project.id).putString("chat",chat).putString("root",project.rootPath).commit()) {"Couldn’t save the report destination. Try again."}
            pending=Request(id,project,prompts)
            ContextCompat.startForegroundService(context,Intent(context,ParallelExecutionService::class.java).putExtra("run",id))
        } catch(e: Exception) {
            pending=null
            mutable.value=preparing.copy(active=false,error="Couldn’t start background execution. Keep the app open, check notification permission and retry.")
            runCatching {store.save(mutable.value)}
            throw e
        }
    }

    @Synchronized fun launch(scope: CoroutineScope, id: String, onChange: (ParallelRunSnapshot)->Unit): Boolean {
        if(runningJob?.isActive==true) return mutable.value.id==id
        val request=pending?.takeIf {it.id==id} ?: return false
        pending=null
        val project=request.project
        val checkpoints=WorkspaceCheckpoints(context.filesDir,context).also {it.configureProjectRoot(project.id,project.rootPath)}
        val active=engineFor?.invoke(project) ?: ParallelRuntimeFactory(context,checkpoints.ensureWorkspace(project.id),project.id).let {factory ->
            ParallelRunEngine(factory.worktrees(),factory::bridge)
        }
        engine=active
        observer=scope.launch {
            active.state.collect {snapshot ->
                if(snapshot.id!=id)return@collect
                // Journal write failure is visible without stopping or fabricating runtime outcomes.
                val saved=withContext(Dispatchers.IO) {runCatching {store.save(snapshot)}}
                val shown=if(saved.isSuccess)snapshot else snapshot.copy(error="Couldn’t save recovery state. Keep the app open and review all worktrees before leaving.")
                mutable.value=shown;onChange(shown)
            }
        }
        runningJob=scope.launch {
            try {active.run(id,request.prompts,project.kind,ProviderProfile(ProviderKind.ANTHROPIC))}
            finally {withContext(NonCancellable) {
                observer?.cancelAndJoin()
                val snapshot=active.state.value
                val saved=withContext(Dispatchers.IO) {runCatching {store.save(snapshot)}}
                mutable.value=if(saved.isSuccess)snapshot else snapshot.copy(error="Couldn’t save the final report. Worktrees are retained; copy the report before leaving.")
                onChange(mutable.value)
            }}
        }
        return true
    }
    @Synchronized fun failStart(id: String) {
        if(mutable.value.id!=id || runningJob?.isActive==true)return
        pending=null
        mutable.value=mutable.value.copy(active=false,error="Couldn’t prepare background execution. Check the source project and retry; retained worktrees were not deleted.")
    }
    internal suspend fun awaitFinished() {runningJob?.join()}
    suspend fun stopAll(id: String) {if(mutable.value.id==id) engine?.stopAll()}
    suspend fun stop(task: String)=engine?.stop(task)
    suspend fun answer(task: String,session: String,approval: String,approved: Boolean)=engine?.answer(task,session,approval,approved)
    fun project(): Project?=AppPreferences(context).loadProjects().firstOrNull {it.id==sourceProjectId}
        ?.let {it.copy(rootPath=meta.getString("root",it.rootPath).orEmpty())}
    fun git(): WorktreeActions {
        check(!mutable.value.active) {"Stop every task before reviewing Git changes."}
        val project=checkNotNull(project()) {"The source project is no longer available. Its worktrees are retained."}
        val checkpoints=WorkspaceCheckpoints(context.filesDir,context).also {it.configureProjectRoot(project.id,project.rootPath)}
        return worktreesFor?.invoke(project) ?: ParallelRuntimeFactory(context,checkpoints.ensureWorkspace(project.id),project.id).worktrees()
    }
    suspend fun archiveUnreadableReport(): String? = withContext(NonCancellable+Dispatchers.IO) {
        if(!reviewLock.tryLock())return@withContext "Finish the current review action before archiving recovery state."
        try {
            check(journalUnreadable && !mutable.value.active) {"No unreadable report needs archiving."}
            reviewMutable.value=reviewMutable.value.copy(busy=true,operation="Archiving unreadable report…")
            if(reviewMutable.value.mergeTaskId!=null) {
                check(!git().mergePending()) {"Finish or abort the pending Git merge in the source terminal, then retry archiving."}
            }
            val directory=File(context.filesDir,"parallel-run")
            val archive=File(directory,"history/unreadable-${UUID.randomUUID()}").apply {check(mkdirs())}
            listOf("report.json","report.json.bak","report.json.new").forEach {name ->
                File(directory,name).takeIf {it.isFile}?.copyTo(File(archive,name),overwrite=false)
            }
            File(archive,"source.txt").writeText("Project: ${sourceProjectId.orEmpty()}\nChat: ${parentChatId.orEmpty()}\n")
            android.util.AtomicFile(File(directory,"report.json")).delete()
            check(meta.edit().remove("merge-task").commit()) {"Couldn’t clear the recovery marker. Reopen the board and retry."}
            journalUnreadable=false
            mutable.value=ParallelRunSnapshot()
            reviewMutable.value=ParallelReviewState()
            null
        } catch(e: Exception) {e.message ?: "Couldn’t archive the report. Your worktrees are retained; try again."}
        finally {reviewMutable.value=reviewMutable.value.copy(busy=false,operation="");reviewLock.unlock()}
    }
    fun terminalBindings(projectId: String): List<File> {
        if(projectId!=sourceProjectId || !trees.isDirectory)return emptyList()
        val project=project() ?: return emptyList()
        val checkpoints=WorkspaceCheckpoints(context.filesDir,context).also {it.configureProjectRoot(project.id,project.rootPath)}
        return worktreeGuestBindings(checkpoints.ensureWorkspace(project.id),trees)
    }
    suspend fun review(taskId: String, action: ParallelReviewAction) {
        if(!reviewLock.tryLock())return
        try {
            val task=state.value.tasks.firstOrNull {it.id==taskId} ?: error("This task is no longer available.")
            val tree=checkNotNull(task.tree) {"This task has no worktree. Review its preparation error."}
            reviewMutable.value=reviewMutable.value.copy(busy=true,taskId=taskId,operation=action.label,error="",detail="")
            val detail=withContext(Dispatchers.IO) {
                val actions=git()
                when(action) {
                    ParallelReviewAction.DIFF -> actions.diff(tree)
                    ParallelReviewAction.COMMIT -> "Task commit: "+actions.commit(tree)
                    ParallelReviewAction.PREPARE_MERGE -> {
                        check(reviewMutable.value.mergeTaskId==null) {"Finish or abort the existing merge first."}
                        check(meta.edit().putString("merge-task",taskId).commit()) {"Couldn’t save merge recovery state. Try again."}
                        reviewMutable.value=reviewMutable.value.copy(mergeTaskId=taskId)
                        val result=try {actions.prepareMerge(tree)} finally {
                            if(!actions.mergePending()) {
                                check(meta.edit().remove("merge-task").commit()) {"Couldn’t clear merge recovery state. Review the source terminal."}
                                reviewMutable.value=reviewMutable.value.copy(mergeTaskId=null)
                            }
                        }
                        (if(result.exit==0)"Review the source workspace before committing.\n" else "Merge needs attention. Resolve and stage conflicts in the source terminal, then finish, or abort to return to the pre-merge workspace.\n")+result.output
                    }
                    ParallelReviewAction.FINISH_MERGE, ParallelReviewAction.ABORT_MERGE -> {
                        check(reviewMutable.value.mergeTaskId==taskId) {"Select the task whose merge is pending."}
                        val result=if(!actions.mergePending()) "No Git merge is pending. Recovery marker cleared; inspect source history before continuing."
                            else if(action==ParallelReviewAction.FINISH_MERGE) "Merge commit: "+actions.finishMerge(tree)
                            else {actions.abortMerge(tree);"Merge aborted. Task worktree and branch retained."}
                        check(meta.edit().remove("merge-task").commit()) {"Git finished, but recovery state could not be cleared. Check the source terminal before continuing."}
                        reviewMutable.value=reviewMutable.value.copy(mergeTaskId=null)
                        result
                    }
                }
            }
            reviewMutable.value=reviewMutable.value.copy(detail=detail)
        } catch(e: CancellationException) {throw e}
        catch(e: Exception) {
            // WorktreeActions errors are recovery copy; runtime/installer internals stay diagnostic-only.
            reviewMutable.value=reviewMutable.value.copy(error="Couldn’t complete this review action. Your worktrees are retained. Inspect the details, then retry or use the source terminal.",detail=e.message.orEmpty())
        } finally {reviewMutable.value=reviewMutable.value.copy(busy=false,operation="");reviewLock.unlock()}
    }
    companion object {
        @Volatile private var instance: ParallelRunController?=null
        fun get(context: Context): ParallelRunController=instance ?: synchronized(this) {
            instance ?: ParallelRunController(context.applicationContext).also {instance=it}
        }
    }
}
