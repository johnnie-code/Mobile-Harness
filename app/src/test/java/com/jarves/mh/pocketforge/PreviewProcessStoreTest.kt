package com.jarves.mh.pocketforge

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PreviewProcessStoreTest {
    private fun stat(pid: Int = 123, group: Int = pid, session: Int = pid, started: String = "900"): String {
        val fields = MutableList(20) { "0" }
        fields[0] = "S"; fields[2] = "$group"; fields[3] = "$session"; fields[19] = started
        return "$pid (name with ) parens) " + fields.joinToString(" ")
    }
    @Test fun durableOwnershipSurvivesNewStoreAndDoesNotAdoptReusedPid() {
        val dir = Files.createTempDirectory("preview-owner").toFile()
        try {
            val record = PreviewProcessRecord("native-project", 5173, PreviewProcessIdentity(123, "900", "boot-a"))
            PreviewProcessStore(File(dir, "owner")).save(record)
            assertEquals(record, PreviewProcessStore(File(dir, "owner")).load())
            assertTrue(record.identity.matches(stat(), "boot-a"))
            assertFalse(record.identity.matches(stat(started = "901"), "boot-a"))
            assertFalse(record.identity.matches(stat(), "boot-b"))
            assertFalse(record.identity.matches(stat(group = 55), "boot-a"))
            assertFalse(record.identity.matches(stat(session = 55), "boot-a"))
            assertFalse(record.identity.matches(stat(pid = 999), "boot-a"))
            PreviewProcessStore(File(dir, "owner")).clear()
            assertNull(PreviewProcessStore(File(dir, "owner")).load())
        } finally { dir.deleteRecursively() }
    }
}
