package com.jarves.mh.pocketforge

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WorkerSafetyTest {
    private fun rejects(block: () -> Unit) {
        try { block(); fail("Expected INVALID_INPUT") }
        catch (error: WorkerFailure) { assertEquals("INVALID_INPUT", error.code) }
    }
    @Test fun pathsStayInsideNativeWorkspace() {
        val root = Files.createTempDirectory("native-project").toFile()
        try {
            assertEquals(File(root, "src/new.txt"), workerPath(root, "src/new.txt"))
            assertEquals(root, workerPath(root, ""))
            listOf("../outside", "src/../../outside", "/workspace/other", "..\\outside").forEach { path -> rejects { workerPath(root, path) } }
        } finally { root.deleteRecursively() }
    }
    @Test fun symlinkAndNonexistentChildrenCannotEscape() {
        val root = Files.createTempDirectory("native-project").toFile()
        val outside = Files.createTempDirectory("other-project").toFile()
        try {
            Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())
            rejects { workerPath(root, "link/new/file.txt") }
            rejects { workerPath(root, "link") }
        } finally { root.deleteRecursively(); outside.deleteRecursively() }
    }
    @Test fun deleteAndRenameRefuseRootEscapeAndOverwrite() {
        val root = Files.createTempDirectory("native-project").toFile()
        try {
            File(root, "source.txt").writeText("original")
            File(root, "existing.txt").writeText("keep")
            rejects { deleteWorkerPath(root, "") }
            rejects { renameWorkerPath(root, "", "new") }
            rejects { renameWorkerPath(root, "source.txt", "../outside") }
            rejects { renameWorkerPath(root, "source.txt", "existing.txt") }
            assertEquals("keep", File(root, "existing.txt").readText())
            Files.createSymbolicLink(File(root, "dangling.txt").toPath(), File(root, "missing.txt").toPath())
            rejects { renameWorkerPath(root, "source.txt", "dangling.txt") }
            Files.createSymbolicLink(File(root, "link-to-existing").toPath(), File(root, "existing.txt").toPath())
            deleteWorkerPath(root, "link-to-existing")
            assertEquals("keep", File(root, "existing.txt").readText())
            renameWorkerPath(root, "source.txt", "renamed.txt")
            assertFalse(File(root, "source.txt").exists())
            assertEquals("original", File(root, "renamed.txt").readText())
            deleteWorkerPath(root, "renamed.txt")
            assertFalse(File(root, "renamed.txt").exists())
        } finally { root.deleteRecursively() }
    }
    @Test fun relativePreviewPathsCannotChooseHost() {
        assertEquals("/index.html?q=one", previewPath("index.html?q=one"))
        listOf("/leading", "//evil.test/", "http://evil.test/", "https://evil.test/", "\\evil", "x\r\nHost: evil").forEach { path -> rejects { previewPath(path) } }
    }
    @Test fun startedJobsAreNotReexecutedAfterRestart() {
        val dir = Files.createTempDirectory("journal").toFile()
        try {
            assertTrue(WorkerJournal(dir).begin("job-1"))
            val restarted = WorkerJournal(dir)
            assertFalse(restarted.begin("job-1"))
            assertEquals(listOf("job-1" to "started"), restarted.pending())
            restarted.finish("job-1", "{completion}")
            assertEquals("{completion}", WorkerJournal(dir).pending().single().second)
            restarted.acknowledge("job-1")
            assertFalse(WorkerJournal(dir).begin("job-1"))
            assertEquals("acknowledged", restarted.pending().single().second)
            rejects { restarted.begin("../bad-id") }
        } finally { dir.deleteRecursively() }
    }
}
