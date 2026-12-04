package com.jarves.mh.runtime

import com.jarves.mh.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal enum class ParallelTaskStatus { PREPARING, RUNNING, WAITING, STOPPING, COMPLETED, FAILED, CANCELLED, INTERRUPTED }
internal data class ParallelTask(
    val id: String, val projectId: String, val slug: String, val prompt: String,
    val tree: WorktreeActions.TaskTree?=null, val status: ParallelTaskStatus=ParallelTaskStatus.PREPARING,
    val sessionId: String="", val output: String="", val detail: String="Preparing worktree…", val error: String="",
    val permissions: List<ToolRequest> = emptyList(), val replying: Set<String> = emptySet(),
    val changes: List<ChangeItem> = emptyList(),
)
internal data class ParallelRunSnapshot(
    val id: String="", val active: Boolean=false, val source: WorktreeActions.Source?=null,
    val tasks: List<ParallelTask> = emptyList(), val error: String="",
)

/** Coordinates existing runtime events; a returned process/session is never evidence of success. */
internal class ParallelRunEngine(
    private val git: WorktreeActions,
    private val runtimeFactory: (ParallelTask)->RuntimeBridge,
    private val completionGraceMs: Long=2_000,
    initialSnapshot: ParallelRunSnapshot=ParallelRunSnapshot(),
) {
    private val mutable=MutableStateFlow(initialSnapshot.also {require(!it.active)})
    val state=mutable.asStateFlow()
    private val lock=Any()
    private val running=AtomicBoolean(false)
    private val stops=ConcurrentHashMap.newKeySet<String>()
    private val runtimes=ConcurrentHashMap<String,RuntimeBridge>()
    private fun publish(block: (ParallelRunSnapshot)->ParallelRunSnapshot) = synchronized(lock) {mutable.value=block(mutable.value)}
    private fun task(id: String, block: (ParallelTask)->ParallelTask) = publish {it.copy(tasks=it.tasks.map {t->if(t.id==id)block(t) else t})}
    private fun current(id: String)=mutable.value.tasks.first {it.id==id}
    private fun terminal(status: ParallelTaskStatus)=status in setOf(ParallelTaskStatus.COMPLETED,ParallelTaskStatus.FAILED,ParallelTaskStatus.CANCELLED,ParallelTaskStatus.INTERRUPTED)

    suspend fun run(id: String, prompts: List<String>, kind: ProjectKind, provider: ProviderProfile) {
        require(id.matches(Regex("[a-z0-9][a-z0-9-]{0,39}")))
        require(prompts.size in 2..3 && prompts.all {it.isNotBlank() && it.length<=32_000} && prompts.sumOf {it.length}<=64_000)
        check(running.compareAndSet(false,true)) {"A parallel run is already active."}
        stops.clear();runtimes.clear()
        publish {ParallelRunSnapshot(id=id,active=true,tasks=prompts.mapIndexed {index,prompt ->
            val n=index+1
            ParallelTask("$id-task-$n","parallel/$id/task-$n","parallel-$id-$n",prompt)
        })}
        try {
            val source=withContext(Dispatchers.IO) {git.source()}
            publish {it.copy(source=source)}
            // Prepare sequentially to avoid racing worktree registration in the shared Git database.
            mutable.value.tasks.forEachIndexed {index,t ->
                if(t.id in stops) task(t.id) {it.copy(status=ParallelTaskStatus.CANCELLED,detail="Stopped before launch")}
                else {
                    val tree=withContext(Dispatchers.IO) {git.create(id,index+1,source)}
                    task(t.id) {it.copy(tree=tree,detail="Worktree ready")}
                }
            }
            coroutineScope {mutable.value.tasks.filter {it.tree!=null}.map {t -> launch {runChild(t,kind,provider)}}.joinAll()}
        } catch(e: CancellationException) {
            withContext(NonCancellable) {stopAll()}
            throw e
        } catch(e: Exception) {
            publish {it.copy(error=e.message ?: "Couldn’t prepare this run. Worktrees have been retained.",tasks=it.tasks.map {t ->
                if(terminal(t.status)) t else t.copy(status=ParallelTaskStatus.FAILED,detail="Run preparation failed",error="Review the project and retry. Any created worktree is retained.")
            })}
        } finally {
            publish {it.copy(active=false,tasks=it.tasks.map {t ->
                if(terminal(t.status)) t else t.copy(status=ParallelTaskStatus.CANCELLED,detail="Interrupted · worktree retained",permissions=emptyList(),replying=emptySet())
            })}
            running.set(false)
        }
    }
    private suspend fun runChild(initial: ParallelTask,kind: ProjectKind,provider: ProviderProfile) = coroutineScope {
        val id=initial.id
        if(id in stops) {task(id) {it.copy(status=ParallelTaskStatus.CANCELLED,detail="Stopped before launch")};return@coroutineScope}
        var runtime: RuntimeBridge?=null
        var collector: Job?=null
        val completed=CompletableDeferred<Boolean>()
        val failure=AtomicReference<String?>(null)
        try {
            val active=runtimeFactory(current(id))
            synchronized(lock) {
                check(runtimes.values.none {it===active}) {"Parallel tasks must use separate runtime instances."}
                runtimes[id]=active
                runtime=active
            }
            if(id in stops) {task(id) {it.copy(status=ParallelTaskStatus.CANCELLED,detail="Stopped before launch")};return@coroutineScope}
            task(id) {it.copy(status=ParallelTaskStatus.RUNNING,detail="Starting agent…")}
            collector=launch(Dispatchers.Unconfined,start=CoroutineStart.UNDISPATCHED) {
                active.events.collect {event ->
                    if(event is RuntimeEvent.SessionStarted) {
                        task(id) {if(it.sessionId.isBlank() || it.sessionId==event.sessionId) it.copy(sessionId=event.sessionId) else it}
                        if(id in stops) launch(Dispatchers.IO) {active.stopActiveSession()}
                    }
                    if(current(id).sessionId!=event.sessionId) return@collect
                    when(event) {
                        is RuntimeEvent.AssistantDelta -> task(id) {it.copy(output=(it.output+event.text).takeLast(64_000))}
                        is RuntimeEvent.AssistantSnapshot -> task(id) {it.copy(output=event.text.takeLast(64_000))}
                        is RuntimeEvent.ToolStarted -> task(id) {it.copy(detail=event.toolName)}
                        is RuntimeEvent.ToolRequested -> task(id) {it.copy(status=if(id in stops)ParallelTaskStatus.STOPPING else ParallelTaskStatus.WAITING,detail="Waiting for your permission",permissions=(it.permissions+event.request).distinctBy {r->r.sessionId to r.approvalId})}
                        is RuntimeEvent.ToolApproved -> acknowledged(id,event.approvalId)
                        is RuntimeEvent.ToolRejected -> acknowledged(id,event.approvalId)
                        is RuntimeEvent.FilesChanged -> task(id) {it.copy(changes=event.changes)}
                        is RuntimeEvent.SessionCompleted -> completed.complete(true)
                        is RuntimeEvent.SessionFailed -> {failure.set(event.reason);completed.complete(false)}
                        else -> Unit
                    }
                }
            }
            active.startSession(initial.projectId,initial.slug,kind,
                "Work only in this task’s current Git worktree. Do not switch branches, merge other tasks or edit the source workspace. Report your changes and remaining gaps.\n\n${initial.prompt}",emptyList(),provider)
            val acknowledged=withTimeoutOrNull(completionGraceMs) {completed.await()}==true
            val review=withContext(Dispatchers.IO) {active.loadPendingChanges(initial.projectId)}
            task(id) {it.copy(changes=review.ifEmpty {it.changes},permissions=emptyList(),replying=emptySet(),
                status=when {acknowledged && failure.get()==null -> ParallelTaskStatus.COMPLETED;id in stops -> ParallelTaskStatus.CANCELLED;else -> ParallelTaskStatus.FAILED},
                detail=if(acknowledged && failure.get()==null) "Report ready for review" else "Worktree retained",
                error=failure.get() ?: if(acknowledged || id in stops) "" else "The runtime ended without a completion event. Review the retained files before retrying.")}
        } catch(e: CancellationException) {
            withContext(NonCancellable) {runCatching {runtime?.stopActiveSession()}}
            task(id) {it.copy(status=ParallelTaskStatus.CANCELLED,detail="Interrupted · worktree retained",permissions=emptyList(),replying=emptySet())}
            throw e
        } catch(e: Exception) {
            task(id) {it.copy(status=if(id in stops)ParallelTaskStatus.CANCELLED else ParallelTaskStatus.FAILED,
                detail="Worktree retained",error=e.message ?: "The task could not finish. Review its files and retry.",permissions=emptyList(),replying=emptySet())}
        } finally {withContext(NonCancellable) {collector?.cancelAndJoin()}}
    }
    private fun acknowledged(id: String,approval: String) = task(id) {
        if(it.permissions.none {request->request.approvalId==approval}) return@task it
        val pending=it.permissions.filterNot {request->request.approvalId==approval}
        it.copy(permissions=pending,replying=it.replying-approval,error="",status=if(id in stops)ParallelTaskStatus.STOPPING else if(pending.isEmpty())ParallelTaskStatus.RUNNING else ParallelTaskStatus.WAITING,
            detail=if(pending.isEmpty()) "Agent continuing" else "Waiting for your permission")
    }
    suspend fun answer(id: String,session: String,approval: String,approved: Boolean) {
        val selected=mutable.value.tasks.firstOrNull {it.id==id} ?: return
        if(selected.status!=ParallelTaskStatus.WAITING || id in stops) return
        val request=selected.permissions.firstOrNull {it.sessionId==session && it.approvalId==approval} ?: return
        var claimed=false
        task(id) {if(approval in it.replying)it else {claimed=true;it.copy(replying=it.replying+approval,error="")}}
        if(!claimed) return
        try {checkNotNull(runtimes[id]).respondToApproval(request,approved)}
        catch(e: CancellationException) {throw e}
        catch(_: Exception) {task(id) {it.copy(replying=it.replying-approval,error="Couldn’t send the decision. Check the task and try again.")}}
    }
    suspend fun stop(id: String) {
        val selected=mutable.value.tasks.firstOrNull {it.id==id} ?: return
        if(terminal(selected.status)) return
        stops.add(id)
        task(id) {it.copy(status=ParallelTaskStatus.STOPPING,detail="Stopping agent…")}
        try {runtimes[id]?.stopActiveSession()}
        catch(e: CancellationException) {throw e}
        catch(_: Exception) {task(id) {it.copy(error="Stop was not confirmed. Try stopping this task again.")}}
    }
    suspend fun stopAll() {mutable.value.tasks.map {it.id}.forEach {stop(it)}}
}
