package com.jarves.mh.phone

import android.content.Context
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Native Android ADB with a private Unix server socket and app-owned pairing keys. No root. */
internal class PhoneAdb(context: Context) {
    private val root=File(context.filesDir,"phone-adb")
    private val binary=File(root,"adb")
    private fun supported() {
        check(Build.VERSION.SDK_INT>=32 && "arm64-v8a" in Build.SUPPORTED_ABIS) {"The pinned ADB client requires ARM64 Android 12L or newer. Accessibility phone actions remain available on supported older versions."}
    }
    suspend fun install(progress: (String)->Unit): String=withContext(Dispatchers.IO) {lock.withLock {
        supported();root.mkdirs()
        if(!binary.isFile || hash(binary)!=BINARY_SHA) {
            progress("Downloading ADB 34.0.0…")
            val archive=File(root,"platform-tools.pending")
            val staged=File(root,"adb.pending")
            try {
                val connection=URL(URL).openConnection() as HttpURLConnection
                connection.connectTimeout=15_000;connection.readTimeout=30_000
                try {
                    check(connection.responseCode==200) {"ADB download failed. Check your connection and retry."}
                    connection.inputStream.use {input->archive.outputStream().use {out->
                        val bytes=ByteArray(32768);var total=0
                        while(true) {currentCoroutineContext().ensureActive();val count=input.read(bytes);if(count<0)break;total+=count;check(total<=20*1024*1024) {"ADB archive exceeds its download limit."};out.write(bytes,0,count)}
                    }}
                } finally {connection.disconnect()}
                progress("Verifying ADB download…")
                check(hash(archive)==ARCHIVE_SHA) {"ADB download verification failed. Retry; no executable was installed."}
                extract(archive,staged)
                check(hash(staged)==BINARY_SHA) {"ADB executable verification failed. Retry; no executable was installed."}
                check(staged.setExecutable(true,true));check(staged.renameTo(binary)) {"Couldn’t save ADB. Free storage and retry."}
            } finally {archive.delete();staged.delete()}
        }
        progress("Checking ADB on this phone…")
        currentCoroutineContext().ensureActive()
        runInterruptible {execute(listOf("version"))}.also {check(it.contains("Android Debug Bridge version 1.0.41")) {"ADB could not verify its version on this phone."}}
    }}
    fun downloaded()=binary.isFile
    suspend fun devices(): String=withContext(Dispatchers.IO) {lock.withLock {verified();runInterruptible {execute(listOf("devices","-l"))}}}
    suspend fun pair(endpoint: String,code: String): String=withContext(Dispatchers.IO) {lock.withLock {
        verified();validateEndpoint(endpoint);require(code.matches(Regex("[0-9]{6}"))) {"Enter Android’s current six-digit pairing code."}
        runInterruptible {execute(listOf("pair",endpoint),code+"\n")}.also {check(it.contains("Successfully paired")) {"Android did not confirm pairing. Open Wireless debugging → Pair device with pairing code and retry with its current pairing port/code."}}
    }}
    suspend fun connect(endpoint: String): String=withContext(Dispatchers.IO) {lock.withLock {
        verified();validateEndpoint(endpoint)
        runInterruptible {execute(listOf("connect",endpoint))}.also {check(it.contains("connected to")) {"ADB did not confirm a connection. Use the debugging address/port, which differs from the pairing port."}}
    }}
    suspend fun shell(target: String,command: String): JSONObject=withContext(Dispatchers.IO) {lock.withLock {
        verified();validateEndpoint(target);require(command.isNotBlank() && command.length<=65536)
        JSONObject().put("output",runInterruptible {execute(listOf("-s",target,"shell",command))}).put("exitCode",0)
    }}
    suspend fun disconnect(): String=withContext(Dispatchers.IO) {lock.withLock {verified();runInterruptible {execute(listOf("disconnect"))}}}
    suspend fun stopServer(): String=withContext(Dispatchers.IO) {lock.withLock {verified();runInterruptible {execute(listOf("kill-server"))}}}
    private fun verified() {supported();check(binary.isFile && hash(binary)==BINARY_SHA) {"Install and check ADB in Settings → Phone control before using this action."}}
    private fun execute(args: List<String>,input: String=""): String {
        val home=File(root,"home").apply {mkdirs()}
        val log=File.createTempFile("adb-",".log",root)
        // localfilesystem sockets live behind Android's private app-directory boundary.
        val process=ProcessBuilder(listOf(binary.path,"-L","localfilesystem:${File(root,"server.sock").path}")+args)
            .directory(root).redirectErrorStream(true).redirectOutput(log).apply {
                environment()["HOME"]=home.path;environment()["ANDROID_USER_HOME"]=File(home,".android").path
                environment()["ANDROID_SDK_HOME"]=home.path;environment()["TMPDIR"]=root.path
                environment().remove("ADB_SERVER_SOCKET");environment().remove("ADB_VENDOR_KEYS")
            }.start()
        return try {
            process.outputStream.bufferedWriter().use {it.write(input)}
            check(process.waitFor(40,TimeUnit.SECONDS)) {"ADB timed out. Check Wireless debugging and retry; no success is assumed."}
            check(log.length()<=1024*1024) {"ADB output exceeds the preview limit. Save large captures to a device file instead."}
            val output=log.readText()
            check(process.exitValue()==0) {"ADB failed. Check the target’s current port, connection and Android authorization, then retry. ${output.takeLast(1000)}"}
            output
        } finally {if(process.isAlive)process.destroyForcibly();log.delete()}
    }
    companion object {
        private val lock=Mutex()
        const val URL="https://github.com/rendiix/termux-adb-fastboot/releases/download/platform-tools-34.0.0/platform-tools-34.0.0.tar.xz"
        const val ARCHIVE_SHA="b9433039ebc73c0e7b1fc7e76b2f2132b0d54b2388acbcfe851ec94104912888"
        const val BINARY_SHA="ff1617d9505b67f3202d18c2b36637cd0011ae26ec320d7caef8c2e83af7fecd"
        fun validateEndpoint(value: String) {
            require(value.matches(Regex("(?:[A-Za-z0-9][A-Za-z0-9.-]*|\\[[0-9a-fA-F:]+]):[0-9]{1,5}")) && value.substringAfterLast(':').toInt() in 1..65535) {"Use Android’s host:port address, with an IPv6 host inside brackets."}
        }
        private fun hash(file: File): String {
            val digest=MessageDigest.getInstance("SHA-256")
            file.inputStream().use {input->val bytes=ByteArray(32768);while(true) {val count=input.read(bytes);if(count<0)break;digest.update(bytes,0,count)}}
            return digest.digest().joinToString("") {"%02x".format(it)}
        }
        private fun extract(archive: File,output: File) {
            var found=false
            TarArchiveInputStream(XZCompressorInputStream(archive.inputStream())).use {tar->
                while(true) {
                    val entry=tar.nextEntry ?: break
                    if(entry.name.removePrefix("./")!="arm64-v8a/bin/adb")continue
                    check(!found && entry.isFile && entry.size in 1..8*1024*1024) {"Unexpected ADB archive entry."}
                    output.outputStream().use {tar.copyTo(it)};found=true
                }
            }
            check(found) {"ADB archive has no ARM64 executable."}
        }
    }
}
