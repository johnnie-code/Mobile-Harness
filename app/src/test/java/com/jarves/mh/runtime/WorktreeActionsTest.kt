package com.jarves.mh.runtime

import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CompletableFuture

class WorktreeActionsTest {
    private lateinit var root: File
    private lateinit var repo: File
    private lateinit var trees: File
    private lateinit var actions: WorktreeActions
    private fun run(at: File,args: List<String>): RepositoryCommandResult {
        val p=ProcessBuilder(args).directory(at).redirectErrorStream(true).apply {
            environment()["GIT_CONFIG_GLOBAL"]="/dev/null";environment()["GIT_CONFIG_SYSTEM"]="/dev/null"
            environment()["GIT_AUTHOR_NAME"]="Test";environment()["GIT_COMMITTER_NAME"]="Test"
            environment()["GIT_AUTHOR_EMAIL"]="test@example.invalid";environment()["GIT_COMMITTER_EMAIL"]="test@example.invalid"
        }.start()
        val output=p.inputStream.bufferedReader().readText();return RepositoryCommandResult(p.waitFor(),output)
    }
    private fun git(at: File=repo,vararg args: String): String = run(at,listOf("git")+args).let {check(it.exit==0) {it.output};it.output.trim()}
    @Before fun setup() {
        root=Files.createTempDirectory("mh-worktrees-").toFile();repo=File(root,"source").apply {mkdirs()};trees=File(root,"tasks")
        git(repo,"init","--initial-branch=dev");File(repo,"shared.txt").writeText("Original\n")
        git(repo,"add",".");git(repo,"commit","-m","Initial")
        actions=WorktreeActions(repo,trees,::run)
    }
    @After fun cleanup() {root.deleteRecursively()}
    @Test fun simultaneousWritersUseSeparateRealGitWorktreesAndLeaveSourceUntouched() {
        val source=actions.source();val a=actions.create("run-a",1,source);val b=actions.create("run-a",2,source)
        listOf(a to "First",b to "Second").map {(tree,text)->CompletableFuture.runAsync {
            File(tree.path,"shared.txt").writeText("$text\n");actions.commit(tree)
        }}.forEach {it.join()}
        assertEquals("Original\n",File(repo,"shared.txt").readText())
        assertEquals("First\n",File(a.path,"shared.txt").readText());assertEquals("Second\n",File(b.path,"shared.txt").readText())
        assertTrue(File(a.path,".git").isFile);assertTrue(git(repo,"worktree","list").contains(b.path.path))
        assertEquals("",git(repo,"status","--porcelain"))
    }
    @Test fun reviewedMergeRequiresAnExplicitCommitAndCanBeAborted() {
        val tree=actions.create("run-b",1,actions.source());File(tree.path,"new.txt").writeText("New\n");actions.commit(tree)
        val before=git(repo,"rev-parse","HEAD")
        assertEquals(0,actions.prepareMerge(tree).exit)
        assertEquals(before,git(repo,"rev-parse","HEAD"));assertTrue(File(repo,"new.txt").isFile)
        actions.abortMerge(tree);assertFalse(File(repo,"new.txt").exists())
        assertTrue(File(tree.path,"new.txt").isFile)
        assertEquals(0,actions.prepareMerge(tree).exit);assertNotEquals(before,actions.finishMerge(tree))
        assertEquals("",git(repo,"status","--porcelain"))
    }
    @Test fun conflictingReportsRetainAllFilesAndAbortRestoresTheFirstReviewedMerge() {
        val source=actions.source();val a=actions.create("run-c",1,source);val b=actions.create("run-c",2,source)
        File(a.path,"shared.txt").writeText("First\n");actions.commit(a)
        File(b.path,"shared.txt").writeText("Second\n");actions.commit(b)
        assertEquals(0,actions.prepareMerge(a).exit);actions.finishMerge(a)
        assertNotEquals(0,actions.prepareMerge(b).exit)
        assertTrue(File(repo,"shared.txt").readText().contains("<<<<<<<"))
        assertThrows(IllegalStateException::class.java) {actions.finishMerge(b)}
        actions.abortMerge(b);assertEquals("First\n",File(repo,"shared.txt").readText())
        assertEquals("Second\n",File(b.path,"shared.txt").readText())
    }
    @Test fun dirtyOrChangedSourceRefusesCreationWithoutDiscardingChanges() {
        val source=actions.source();File(repo,"untracked").writeText("Keep")
        assertThrows(IllegalStateException::class.java) {actions.create("run-d",1,source)}
        assertEquals("Keep",File(repo,"untracked").readText());git(repo,"add",".");git(repo,"commit","-m","Advance")
        assertThrows(IllegalStateException::class.java) {actions.create("run-d",1,source)}
        assertFalse(File(trees,"run-d/task-1").exists())
    }
    @Test fun branchChangesAndUncommittedReportsCannotBeSilentlyMerged() {
        val tree=actions.create("run-e",1,actions.source());File(tree.path,"shared.txt").writeText("Retained")
        assertThrows(IllegalStateException::class.java) {actions.prepareMerge(tree)}
        actions.commit(tree);git(repo,"switch","-c","other")
        assertThrows(IllegalStateException::class.java) {actions.prepareMerge(tree)}
        git(tree.path,"switch","-c","changed")
        assertThrows(IllegalStateException::class.java) {actions.commit(tree)}
        assertEquals("Retained",File(tree.path,"shared.txt").readText())
    }
    @Test fun pathTraversalAndOptionLikeRunIdentifiersNeverReachGit() {
        val source=actions.source()
        listOf("../escape","--force","has space","").forEach {id ->
            assertThrows(IllegalArgumentException::class.java) {actions.create(id,1,source)}
        }
        assertFalse(trees.exists());assertEquals("dev",git(repo,"branch","--show-current"))
    }
    @Test fun reviewIncludesNewTextButDoesNotFollowSymlinksOrReadBinaryAsText() {
        val tree=actions.create("run-review",1,actions.source())
        File(tree.path,"new.txt").writeText("Review this new content")
        File(tree.path,"binary.bin").writeBytes(byteArrayOf(0,1,2))
        val outside=File(root,"outside.txt").apply {writeText("Do not leak outside")}
        java.nio.file.Files.createSymbolicLink(File(tree.path,"link.txt").toPath(),outside.toPath())
        val diff=actions.diff(tree)
        assertTrue(diff.contains("Review this new content"));assertTrue(diff.contains("Binary file"))
        assertTrue(diff.contains("Symbolic link"));assertFalse(diff.contains("Do not leak outside"))
    }

}
