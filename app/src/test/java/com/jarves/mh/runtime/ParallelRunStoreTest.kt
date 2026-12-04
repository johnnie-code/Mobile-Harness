package com.jarves.mh.runtime

import com.jarves.mh.model.RiskLevel
import com.jarves.mh.model.ToolRequest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE)
class ParallelRunStoreTest {
    private lateinit var root: File
    private lateinit var journal: File
    private lateinit var trees: File
    private lateinit var store: ParallelRunStore
    @Before fun setup() {root=Files.createTempDirectory("parallel-store").toFile();journal=File(root,"run.json");trees=File(root,"trees");store=ParallelRunStore(journal,trees)}
    @After fun cleanup() {root.deleteRecursively()}
    private fun task(status: ParallelTaskStatus)=ParallelTask("run-task-1","parallel/run/task-1","parallel-run-1","Implement carefully",
        WorktreeActions.TaskTree(File(trees,"run/task-1"),"mh/subagents/run/task-1",WorktreeActions.Source("head","dev")),status,
        "session","Report",permissions=listOf(ToolRequest("approval","session","Write","Private",risk=RiskLevel.HIGH)),replying=setOf("approval"))
    @Test fun restartMarksEveryActiveStateInterruptedAndNeverReplaysPermission() {
        listOf(ParallelTaskStatus.PREPARING,ParallelTaskStatus.RUNNING,ParallelTaskStatus.WAITING,ParallelTaskStatus.STOPPING).forEach {status ->
            store.save(ParallelRunSnapshot("run",true,tasks=listOf(task(status))))
            val recovered=store.load();assertFalse(recovered.active)
            assertEquals(ParallelTaskStatus.INTERRUPTED,recovered.tasks.single().status)
            assertTrue(recovered.tasks.single().permissions.isEmpty());assertTrue(recovered.tasks.single().replying.isEmpty())
            assertFalse(journal.readText().contains("approval"))
        }
    }
    @Test fun completedReportAndWorktreeSurviveAndReadDoesNotInventCompletion() {
        store.save(ParallelRunSnapshot("run",false,tasks=listOf(task(ParallelTaskStatus.COMPLETED))))
        val recovered=store.load().tasks.single()
        assertEquals(ParallelTaskStatus.COMPLETED,recovered.status);assertEquals("Report",recovered.output)
        assertEquals(File(trees,"run/task-1").canonicalFile,recovered.tree!!.path)
    }
    @Test fun corruptJournalIsRetainedAndNeverBecomesAnEmptySuccess() {
        journal.writeText("broken")
        val recovered=store.load();assertFalse(recovered.active);assertTrue(recovered.error.contains("Couldn’t read"))
        assertEquals("broken",journal.readText())
    }
    @Test fun restoredTreeCannotPointOutsideItsControlledRunDirectory() {
        store.save(ParallelRunSnapshot("run",false,tasks=listOf(task(ParallelTaskStatus.FAILED))))
        val json=org.json.JSONObject(journal.readText())
        json.getJSONArray("tasks").getJSONObject(0).getJSONObject("tree").put("path",root.canonicalPath)
        journal.writeText(json.toString())
        assertTrue(store.load().error.contains("Couldn’t read"))
    }
}
