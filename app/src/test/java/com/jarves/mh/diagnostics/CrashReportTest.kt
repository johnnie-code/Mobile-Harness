package com.jarves.mh.diagnostics

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashReportTest {
    @get:Rule val temp = TemporaryFolder()
    @Test fun persistsCauseAcrossRestartAndKeepsTraceAfterContinue() {
        val dir = temp.newFolder()
        val report = CrashReport(dir)
        assertFalse(report.hasPending())
        report.record(Thread("main"), IllegalStateException("registry startup", IllegalArgumentException("invalid capability")))
        val restarted = CrashReport(dir)
        assertTrue(restarted.hasPending())
        assertTrue(restarted.read().contains("Thread: main"))
        assertTrue(restarted.read().contains("Caused by: java.lang.IllegalArgumentException: invalid capability"))
        restarted.acknowledge()
        assertFalse(CrashReport(dir).hasPending())
        assertTrue(CrashReport(dir).read().contains("registry startup"))
    }
}
