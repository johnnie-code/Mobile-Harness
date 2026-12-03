package com.jarves.mh.runtime

import com.jarves.mh.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ParallelRunEngineTest {
    private lateinit var root: File
    private lateinit var source: File
    private lateinit var git: WorktreeActions
    private val provider=ProviderProfile(ProviderKind.ANTHROPIC)
    private fun command(at: File,args: List<String>): RepositoryCommandResult {
        val p=ProcessBuilder(args).directory(at).redirectErrorStream(true).apply {
            environment()["GIT_CONFIG_GLOBAL"]="/dev/null";environment()["GIT_CONFIG_SYSTEM"]="/dev/null"
            environment()["GIT_AUTHOR_NAME"]="Test";environment()["GIT_COMMITTER_NAME"]="Test"
            environment()["GIT_AUTHOR_EMAIL"]="test@example.invalid";environment()["GIT_COMMITTER_EMAIL"]="test@example.invalid"
        }.start()
        val out=p.inputStream.bufferedReader().readText();return RepositoryCommandResult(p.waitFor(),out)
    }
    @Before fun setup() {
        root=Files.createTempDirectory("mh-parallel-").toFile();source=File(root,"source").apply {mkdirs()}
        listOf(listOf("git","init","--initial-branch=dev"),listOf("git","commit","--allow-empty","-m","Initial")).forEach {
            val result=command(source,it);assertEquals(result.output,0,result.exit)
        }
        git=WorktreeActions(source,File(root,"trees"),::command)
    }
    @After fun cleanup() {root.deleteRecursively()}
    private class Agent(val task: ParallelTask,val body: suspend Agent.()->Unit): RuntimeBridge {
        private val bus=MutableSharedFlow<RuntimeEvent>(extraBufferCapacity=64)
        override val events=bus.asSharedFlow()
        val stopped=CompletableDeferred<Unit>();val decision=CompletableDeferred<Boolean>()
        val replies=mutableListOf<Pair<ToolRequest,Boolean>>()
        var changes: List<ChangeItem> = emptyList()
        suspend fun emit(event: RuntimeEvent) {bus.emit(event)}
        suspend fun complete() {emit(RuntimeEvent.SessionCompleted(task.id))}
        override suspend fun startSession(projectId: String,projectSlug: String,projectKind: ProjectKind,prompt: String,conversationHistory: List<ChatMessage>,provider: ProviderProfile): String {
            assertEquals(task.projectId,projectId);assertEquals(task.slug,projectSlug)
            emit(RuntimeEvent.SessionStarted(task.id));body();return task.id
        }
        override suspend fun respondToApproval(request: ToolRequest,approved: Boolean) {
            replies.add(request to approved)
            emit(if(approved)RuntimeEvent.ToolApproved(task.id,request.approvalId) else RuntimeEvent.ToolRejected(task.id,request.approvalId))
            decision.complete(approved)
        }
        override suspend fun stopActiveSession() {stopped.complete(Unit)}
        override suspend fun stopSession(sessionId: String)=stopActiveSession()
        override suspend fun loadPendingChanges(projectId: String)=changes
        override suspend fun undoLastChanges(projectId: String)=false
        override suspend fun acceptLastChanges(projectId: String) {}
        override suspend fun undoFileChange(projectId: String,path: String)=false
        override suspend fun acceptFileChange(projectId: String,path: String)=false
    }
    @Test fun childrenActuallyOverlapAndKeepReportsInSeparateWorktrees()=runBlocking {
        withTimeout(10_000) {
            val count=AtomicInteger();val both=CompletableDeferred<Unit>()
            val engine=ParallelRunEngine(git,{t->Agent(t) {
                if(count.incrementAndGet()==2)both.complete(Unit)
                both.await();File(task.tree!!.path,"result.txt").writeText(task.prompt)
                emit(RuntimeEvent.AssistantDelta(task.id,"Report ${task.prompt}"));complete()
            }},50)
            engine.run("overlap",listOf("First","Second"),ProjectKind.PROJECT,provider)
            assertEquals(2,count.get());assertFalse(engine.state.value.active)
            engine.state.value.tasks.forEach {t ->
                assertEquals(ParallelTaskStatus.COMPLETED,t.status)
                assertEquals(t.prompt,File(t.tree!!.path,"result.txt").readText());assertEquals("Report ${t.prompt}",t.output)
            }
            assertFalse(File(source,"result.txt").exists())
        }
    }
    @Test fun returningWithoutACompletionEventIsNeverSuccess()=runBlocking {
        val engine=ParallelRunEngine(git,{Agent(it) {}},20)
        engine.run("missing-event",listOf("One","Two"),ProjectKind.PROJECT,provider)
        assertTrue(engine.state.value.tasks.all {it.status==ParallelTaskStatus.FAILED && it.error.contains("without a completion event")})
    }
    @Test fun failedTurnsRetainChangedFilesAndReviewData()=runBlocking {
        val engine=ParallelRunEngine(git,{Agent(it) {
            File(task.tree!!.path,"retained.txt").writeText("Keep this")
            changes=listOf(ChangeItem("retained.txt",1,0));emit(RuntimeEvent.FilesChanged(task.id,changes))
            emit(RuntimeEvent.SessionFailed(task.id,"Connection lost"))
        }},20)
        engine.run("failed-review",listOf("One","Two"),ProjectKind.PROJECT,provider)
        engine.state.value.tasks.forEach {assertEquals(ParallelTaskStatus.FAILED,it.status);assertEquals("Connection lost",it.error)
            assertEquals("retained.txt",it.changes.single().path);assertTrue(File(it.tree!!.path,"retained.txt").exists())}
    }
    @Test fun equalApprovalIdsAreScopedToTheirTaskAndSessionAndNeverAutoApproved()=runBlocking {
        withTimeout(10_000) {
            val agents=ConcurrentHashMap<String,Agent>()
            val engine=ParallelRunEngine(git,{t->Agent(t) {
                emit(RuntimeEvent.ToolRequested(task.id,ToolRequest("same-id",task.id,"Write","Review this edit",risk=RiskLevel.HIGH)))
                if(decision.await())complete() else emit(RuntimeEvent.SessionFailed(task.id,"Denied by user"))
            }.also {agents[t.id]=it}},50)
            val run=launch {engine.run("approvals",listOf("One","Two"),ProjectKind.PROJECT,provider)}
            val waiting=engine.state.first {it.tasks.size==2 && it.tasks.all {t->t.status==ParallelTaskStatus.WAITING}}
            assertTrue(agents.values.all {it.replies.isEmpty()})
            val a=waiting.tasks[0];val b=waiting.tasks[1]
            engine.answer(a.id,b.sessionId,"same-id",true);assertTrue(agents.values.all {it.replies.isEmpty()})
            engine.answer(a.id,a.sessionId,"same-id",true);engine.answer(a.id,a.sessionId,"same-id",true)
            engine.answer(b.id,b.sessionId,"same-id",false);run.join()
            assertEquals(listOf(true),agents[a.id]!!.replies.map {it.second});assertEquals(listOf(false),agents[b.id]!!.replies.map {it.second})
            assertEquals(ParallelTaskStatus.COMPLETED,engine.state.value.tasks[0].status)
            assertEquals(ParallelTaskStatus.FAILED,engine.state.value.tasks[1].status)
            assertTrue(engine.state.value.tasks.all {it.permissions.isEmpty()})
        }
    }
    @Test fun stoppingAllWaitsForRuntimeCleanupAndRetainsEveryWorktree()=runBlocking {
        withTimeout(10_000) {
            val engine=ParallelRunEngine(git,{Agent(it) {
                File(task.tree!!.path,"retained.txt").writeText("Unfinished")
                stopped.await();emit(RuntimeEvent.SessionFailed(task.id,"Stopped by user"))
            }},50)
            val run=launch {engine.run("stop-all",listOf("One","Two"),ProjectKind.PROJECT,provider)}
            engine.state.first {it.tasks.size==2 && it.tasks.all {t->t.sessionId.isNotEmpty()}}
            engine.stopAll();run.join()
            assertFalse(engine.state.value.active)
            engine.state.value.tasks.forEach {assertEquals(ParallelTaskStatus.CANCELLED,it.status);assertTrue(File(it.tree!!.path,"retained.txt").exists())}
            engine.stop("stale-notification");engine.answer("stale-notification","old","old",true)
        }
    }
    @Test fun sharedRuntimeInstanceIsRejectedInsteadOfMixingSessions()=runBlocking {
        var shared: Agent?=null
        val engine=ParallelRunEngine(git,{t->shared ?: Agent(t) {delay(20);complete()}.also {shared=it}},50)
        engine.run("shared-instance",listOf("One","Two"),ProjectKind.PROJECT,provider)
        assertEquals(1,engine.state.value.tasks.count {it.status==ParallelTaskStatus.COMPLETED})
        assertTrue(engine.state.value.tasks.any {it.error.contains("separate runtime instances")})
    }
    @Test fun preparationFailureKeepsOwnerFilesAndNeverLaunchesAgents()=runBlocking {
        File(source,"owner.txt").writeText("Keep")
        var launched=false
        val engine=ParallelRunEngine(git,{launched=true;Agent(it) {complete()}},20)
        engine.run("dirty-source",listOf("One","Two"),ProjectKind.PROJECT,provider)
        assertFalse(launched);assertFalse(engine.state.value.active);assertTrue(engine.state.value.error.isNotBlank())
        assertEquals("Keep",File(source,"owner.txt").readText());assertTrue(engine.state.value.tasks.all {it.status==ParallelTaskStatus.FAILED})
    }
    @Test fun cancellingTheCoordinatorStopsEveryChildWithoutLosingFiles()=runBlocking {
        withTimeout(10_000) {
            val agents=ConcurrentHashMap<String,Agent>()
            val engine=ParallelRunEngine(git,{t->Agent(t) {
                File(task.tree!!.path,"interrupted.txt").writeText("Keep")
                awaitCancellation()
            }.also {agents[t.id]=it}},20)
            val run=launch {engine.run("cancel-parent",listOf("One","Two"),ProjectKind.PROJECT,provider)}
            engine.state.first {it.tasks.size==2 && it.tasks.all {t->t.sessionId.isNotEmpty()}}
            run.cancelAndJoin()
            assertTrue(agents.values.all {it.stopped.isCompleted})
            assertFalse(engine.state.value.active)
            engine.state.value.tasks.forEach {assertEquals(ParallelTaskStatus.CANCELLED,it.status);assertTrue(File(it.tree!!.path,"interrupted.txt").exists())}
        }
    }

}
