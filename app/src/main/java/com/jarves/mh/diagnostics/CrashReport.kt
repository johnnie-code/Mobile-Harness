package com.jarves.mh.diagnostics

import java.io.File

/** Private on-device diagnostics. Never uploaded automatically. */
class CrashReport(private val directory: File) {
    private val trace get() = File(directory, "last-crash.txt")
    private val pending get() = File(directory, "crash-pending")
    @Synchronized fun record(thread: Thread, error: Throwable, build: String = "unknown") {
        directory.mkdirs()
        val temp = File(directory, "last-crash.tmp")
        temp.outputStream().use {
            it.write("Build: $build\nTime: ${java.time.Instant.now()}\nThread: ${thread.name}\n${error.stackTraceToString()}".toByteArray())
            it.fd.sync()
        }
        check(temp.renameTo(trace))
        pending.writeText("pending")
    }
    fun hasPending() = pending.exists() && trace.exists()
    fun read(): String = trace.readText()
    fun acknowledge() { pending.delete() }
}
