package com.jarves.mh.pocketforge

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.nio.file.Files
import java.io.File

class DeviceLedgerTest {
    private fun task(ledger: DeviceLedger, id: String = "job", operation: String = "files.write") {
        ledger.begin(id, id, JSONObject().put("operation", operation).put("projectId", "p").put("path", "hello.txt"), "agent")
    }
    @Test fun historyAndControlsSurviveReopenAndRecoverWithoutReplay() {
        val root = Files.createTempDirectory("ledger").toFile()
        val first = DeviceLedger(root)
        task(first)
        first.accepting(false)
        first.control("job", "pause")
        val reopened = DeviceLedger(root)
        assertFalse(reopened.accepting())
        assertEquals("pause", reopened.control("job"))
        reopened.interrupted()
        assertEquals("interrupted", reopened.rows("tasks").single().getString("status"))
        assertThrows(IllegalStateException::class.java) { reopened.control("job", "run") }
        assertTrue(reopened.rows("activity").size >= 3)
    }
    @Test fun artifactsAreCopiedAndValidatedAndDeleted() {
        val root = Files.createTempDirectory("vault").toFile()
        val source = File(root, "hello.txt").apply { writeText("original") }
        val ledger = DeviceLedger(File(root, "ledger"))
        val id = ledger.capture(source, "p", "a", "test").getString("id")
        source.writeText("changed")
        assertEquals("original", ledger.artifact(id).readText())
        val reopened = DeviceLedger(File(root, "ledger"))
        assertEquals("original", reopened.artifact(id).readText())
        reopened.artifact(id).delete()
        assertThrows(IllegalStateException::class.java) { reopened.artifact(id) }
        reopened.deleteArtifact(id)
        assertTrue(reopened.rows("artifacts").isEmpty())
    }
    @Test fun restoreWriteDeleteAndRenameBeforeImagesIncludingMissingPaths() {
        val root = Files.createTempDirectory("restore").toFile()
        val workspace = File(root, "project").apply { mkdirs() }
        val file = File(workspace, "hello.txt").apply { writeText("before") }
        val ledger = DeviceLedger(File(root, "ledger"))
        task(ledger)
        ledger.snapshot("job", workspace, listOf("hello.txt", "new.txt"))
        file.delete()
        File(workspace, "new.txt").writeText("after")
        ledger.result("job", JSONObject().put("result", JSONObject().put("ok", true)))
        val reopened = DeviceLedger(File(root, "ledger"))
        reopened.rollback("job", workspace)
        assertEquals("before", file.readText())
        assertFalse(File(workspace, "new.txt").exists())
        assertEquals("rolled back", reopened.rows("tasks").single().getString("status"))
    }
    @Test fun rollbackRefusesEscapesSymlinksAndActiveTasks() {
        val root = Files.createTempDirectory("safe").toFile()
        val workspace = File(root, "project").apply { mkdirs() }
        val ledger = DeviceLedger(File(root, "ledger"))
        task(ledger)
        assertThrows(WorkerFailure::class.java) { ledger.snapshot("job", workspace, listOf("../outside")) }
        File(workspace, "hello.txt").writeText("before")
        ledger.snapshot("job", workspace, listOf("hello.txt"))
        assertThrows(IllegalStateException::class.java) { ledger.rollback("job", workspace) }
        Files.createSymbolicLink(File(workspace, "link").toPath(), File(workspace, "hello.txt").toPath())
        assertThrows(IllegalArgumentException::class.java) { ledger.snapshot("job", workspace, listOf("link")) }
    }
    @Test fun activityIsBoundedPerAgentProjectAndOutputTailIsBounded() {
        val ledger = DeviceLedger(Files.createTempDirectory("bounded").toFile())
        task(ledger)
        repeat(110) { ledger.event("job", "executing", "x".repeat(10000)) }
        assertEquals(100, ledger.rows("activity").size)
        assertEquals(8192, ledger.rows("activity").first().getString("output").length)
    }
    @Test fun oversizedSnapshotsFailBeforeChangingProjectAndOlderSnapshotsAreEvicted() {
        val root = Files.createTempDirectory("quota").toFile()
        val workspace = File(root, "p").apply { mkdirs() }
        val file = File(workspace, "large.bin")
        java.io.RandomAccessFile(file, "rw").use { it.setLength(8L * 1024 * 1024 + 1) }
        val ledger = DeviceLedger(File(root, "ledger"))
        task(ledger)
        assertThrows(IllegalArgumentException::class.java) { ledger.snapshot("job", workspace, listOf("large.bin")) }
        assertEquals(8L * 1024 * 1024 + 1, file.length())
        java.io.RandomAccessFile(file, "rw").use { it.setLength(8L * 1024 * 1024) }
        repeat(5) { index ->
            task(ledger, "job$index")
            ledger.snapshot("job$index", workspace, listOf("large.bin"))
            ledger.result("job$index", JSONObject())
        }
        assertTrue(ledger.diskUsage().second <= 32L * 1024 * 1024)
        assertFalse(ledger.rows("tasks").first { it.getString("key") == "job0" }.has("snapshot"))
    }
    @Test fun rollbackRejectsAReplacedSymlinkWithoutTouchingItsTarget() {
        val root = Files.createTempDirectory("link").toFile()
        val workspace = File(root, "p").apply { mkdirs() }
        val file = File(workspace, "hello.txt").apply { writeText("before") }
        val other = File(workspace, "other.txt").apply { writeText("keep") }
        val ledger = DeviceLedger(File(root, "ledger"))
        task(ledger)
        ledger.snapshot("job", workspace, listOf("hello.txt"))
        ledger.result("job", JSONObject())
        file.delete()
        Files.createSymbolicLink(file.toPath(), other.toPath())
        assertThrows(IllegalArgumentException::class.java) { ledger.rollback("job", workspace) }
        assertEquals("keep", other.readText())
    }
    @Test fun failedMetadataWriteDoesNotLeaveAnArtifactOrCheckpointEntry() {
        val root = Files.createTempDirectory("write-failure").toFile()
        val store = File(root, "ledger")
        val ledger = DeviceLedger(store)
        task(ledger)
        val file = File(root, "hello.txt").apply { writeText("keep") }
        val blockedTemp = File(store, "index.tmp").apply { mkdir() }
        assertThrows(java.io.IOException::class.java) { ledger.capture(file, "p", "a", "test") }
        assertTrue(ledger.rows("artifacts").isEmpty())
        assertEquals(0L, ledger.diskUsage().first)
        val workspace = File(root, "project").apply { mkdir() }
        File(workspace, "hello.txt").writeText("before")
        assertThrows(java.io.IOException::class.java) { ledger.snapshot("job", workspace, listOf("hello.txt")) }
        assertFalse(ledger.rows("tasks").single().has("snapshot"))
        assertEquals("before", File(workspace, "hello.txt").readText())
        blockedTemp.delete()
        ledger.capture(file, "p", "a", "test")
        assertEquals(1, DeviceLedger(store).rows("artifacts").size)
    }
    @Test fun damagedHistoryIsNotSilentlyOverwritten() {
        val root = Files.createTempDirectory("damaged").toFile()
        File(root, "index.json").writeText("broken")
        assertThrows(org.json.JSONException::class.java) { DeviceLedger(root) }
        assertEquals("broken", File(root, "index.json").readText())
    }
}
