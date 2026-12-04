package com.jarves.mh.runtime

import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE)
class ParallelRunControllerTest {
    private val context get()=RuntimeEnvironment.getApplication()
    private lateinit var repo: File
    private lateinit var trees: File
    private lateinit var git: WorktreeActions
    private val project=Project(id="controller-source",name="Source",description="",language="Kotlin")
    private fun command(at: File,args: List<String>): RepositoryCommandResult {
        val p=ProcessBuilder(args).directory(at).redirectErrorStream(true).apply {
            environment()["GIT_CONFIG_GLOBAL"]="/dev/null";environment()["GIT_CONFIG_SYSTEM"]="/dev/null"
            environment()["GIT_AUTHOR_NAME"]="Test";environment()["GIT_COMMITTER_NAME"]="Test"
            environment()["GIT_AUTHOR_EMAIL"]="test@example.invalid";environment()["GIT_COMMITTER_EMAIL"]="test@example.invalid"
        }.start()
        val out=p.inputStream.bufferedReader().readText();return RepositoryCommandResult(p.waitFor(),out)
    }
    @Before fun setup() {
        File(context.filesDir,"parallel-run").deleteRecursively();File(context.filesDir,"workspaces").deleteRecursively()
        context.getSharedPreferences("parallel-run",0).edit().clear().commit()
        AppPreferences(context).saveProjects(listOf(project))
        repo=File(context.filesDir,"workspaces/${project.id}").apply {mkdirs()};trees=File(context.filesDir,"workspaces/parallel")
        listOf(listOf("git","init","--initial-branch=dev"),listOf("git","commit","--allow-empty","-m","Initial")).forEach {assertEquals(0,command(repo,it).exit)}
        git=WorktreeActions(repo,trees,::command)
    }
    private fun controller()=ParallelRunController(context,{ParallelRunEngine(git,{t -> object: RuntimeBridge {
        private val bus=MutableSharedFlow<RuntimeEvent>(extraBufferCapacity=16)
        override val events=bus.asSharedFlow()
        override suspend fun startSession(projectId: String,projectSlug: String,projectKind: ProjectKind,prompt: String,conversationHistory: List<ChatMessage>,provider: ProviderProfile): String {
            bus.emit(RuntimeEvent.SessionStarted(t.id));bus.emit(RuntimeEvent.AssistantDelta(t.id,"Task report"));bus.emit(RuntimeEvent.SessionCompleted(t.id));return t.id
        }
        override suspend fun respondToApproval(request: ToolRequest,approved: Boolean) {}
        override suspend fun stopSession(sessionId: String) {}
        override suspend fun stopActiveSession() {}
        override suspend fun loadPendingChanges(projectId: String)=emptyList<ChangeItem>()
        override suspend fun undoLastChanges(projectId: String)=false
        override suspend fun acceptLastChanges(projectId: String) {}
        override suspend fun undoFileChange(projectId: String,path: String)=false
        override suspend fun acceptFileChange(projectId: String,path: String)=false
    }},20)},{git})
    private suspend fun run(scope: CoroutineScope, controller: ParallelRunController) {
        controller.start(project,"parent-chat",listOf("One","Two"))
        assertTrue(controller.state.value.active)
        assertTrue(controller.launch(scope,controller.state.value.id) {})
        controller.awaitFinished()
    }
    @Test fun finalJournalWinsOverTheObserverAndNewRunArchivesThePriorReport()=runBlocking {
        withTimeout(10_000) {
            val c=controller();run(this,c)
            val first=c.state.value
            assertTrue(first.tasks.all {it.status==ParallelTaskStatus.COMPLETED});assertFalse(first.active)
            val restored=controller();assertEquals("parent-chat",restored.parentChatId)
            assertEquals(first.tasks.map {it.output},restored.state.value.tasks.map {it.output})
            assertTrue(restored.state.value.tasks.all {it.status==ParallelTaskStatus.COMPLETED})
            run(this,c)
            assertNotEquals(first.id,c.state.value.id)
            assertTrue(File(context.filesDir,"parallel-run/history/${first.id}/report.json").isFile)
            assertTrue(first.tasks.all {it.tree!!.path.isDirectory})
        }
    }
    @Test fun failedMergePreparationClearsMarkerAndPendingMergeSurvivesControllerRecreation()=runBlocking {
        withTimeout(10_000) {
            val c=controller();run(this,c)
            val task=c.state.value.tasks.first();File(task.tree!!.path,"new.txt").writeText("New")
            c.review(task.id,ParallelReviewAction.COMMIT)
            assertEquals("",c.reviewState.value.error)
            File(repo,"owner.txt").writeText("Keep")
            c.review(task.id,ParallelReviewAction.PREPARE_MERGE)
            assertTrue(c.reviewState.value.error.isNotBlank());assertNull(c.reviewState.value.mergeTaskId)
            assertFalse(git.mergePending());File(repo,"owner.txt").delete()
            c.review(task.id,ParallelReviewAction.PREPARE_MERGE)
            assertEquals(task.id,c.reviewState.value.mergeTaskId);assertTrue(git.mergePending())
            val restored=controller();assertEquals(task.id,restored.reviewState.value.mergeTaskId)
            restored.review(task.id,ParallelReviewAction.FINISH_MERGE)
            assertEquals("",restored.reviewState.value.error);assertNull(restored.reviewState.value.mergeTaskId)
            assertFalse(git.mergePending());assertTrue(File(repo,"new.txt").isFile)
        }
    }
    @Test fun unreadableReportCanBeArchivedWithoutRemovingRetainedWorktrees()=runBlocking {
        withTimeout(10_000) {
            val journal=File(context.filesDir,"parallel-run/report.json").apply {parentFile!!.mkdirs();writeText("Unfinished journal")}
            val retained=File(trees,"retained/keep.txt").apply {parentFile!!.mkdirs();writeText("Keep")}
            val c=controller();assertTrue(c.state.value.error.contains("Couldn’t read"))
            assertNull(c.archiveUnreadableReport())
            assertFalse(journal.exists());assertEquals("Keep",retained.readText())
            val archive=File(context.filesDir,"parallel-run/history").listFiles()!!.single()
            assertEquals("Unfinished journal",File(archive,"report.json").readText())
            run(this,c);assertTrue(c.state.value.tasks.all {it.status==ParallelTaskStatus.COMPLETED})
        }
    }

}
