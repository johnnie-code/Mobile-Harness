package com.jarves.mh.pocketforge

import java.io.File
import java.util.Properties

/** A PID alone is unsafe after restart: require boot, start time, session and process group. */
internal data class PreviewProcessIdentity(val pid: Int, val started: String, val boot: String) {
    fun matches(stat: String, currentBoot: String): Boolean {
        val fields = stat.substringAfterLast(") ").split(' ')
        return boot == currentBoot && stat.substringBefore(' ').toIntOrNull() == pid &&
            fields.getOrNull(0) != "Z" && fields.getOrNull(2) == pid.toString() &&
            fields.getOrNull(3) == pid.toString() && fields.getOrNull(19) == started
    }
    companion object {
        fun read(pid: Int, proc: File = File("/proc")): PreviewProcessIdentity? = runCatching {
            require(pid > 1)
            val stat = File(proc, "$pid/stat").readText()
            val fields = stat.substringAfterLast(") ").split(' ')
            PreviewProcessIdentity(pid, fields[19], File(proc, "sys/kernel/random/boot_id").readText().trim())
                .takeIf { it.matches(stat, it.boot) }
        }.getOrNull()
    }
}

internal data class PreviewProcessRecord(val projectId: String, val port: Int, val identity: PreviewProcessIdentity)

/** Single native preview owner, persisted before readiness is returned. Never claims arbitrary ports. */
internal class PreviewProcessStore(private val file: File) {
    fun load(): PreviewProcessRecord? = runCatching {
        val p = Properties().apply { file.inputStream().use { load(it) } }
        PreviewProcessRecord(p.getProperty("projectId"), p.getProperty("port").toInt(),
            PreviewProcessIdentity(p.getProperty("pid").toInt(), p.getProperty("started"), p.getProperty("boot")))
    }.getOrNull()
    fun save(record: PreviewProcessRecord) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        val p = Properties().apply {
            setProperty("projectId", record.projectId); setProperty("port", record.port.toString())
            setProperty("pid", record.identity.pid.toString()); setProperty("started", record.identity.started)
            setProperty("boot", record.identity.boot)
        }
        java.io.FileOutputStream(temporary).use { p.store(it, "Native preview ownership"); it.fd.sync() }
        check(temporary.renameTo(file)) { "Cannot persist preview ownership" }
    }
    fun clear() { check(!file.exists() || file.delete()) { "Cannot clear preview ownership" } }
}
