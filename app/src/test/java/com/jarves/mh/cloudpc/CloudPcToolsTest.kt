package com.jarves.mh.cloudpc

import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcToolsTest {
    private fun execute(op: String,args: JSONObject): Pair<Int,String> {
        val p=ProcessBuilder("sh","-c",CloudPcTools.command(op,args)).redirectErrorStream(true).start()
        val output=p.inputStream.bufferedReader().readText(); return p.waitFor() to output
    }
    @Test fun uploadDownloadRenameDeleteRoundTripWithShellMetacharacters() {
        val dir=kotlin.io.path.createTempDirectory("pc-files").toFile()
        try {
            val file=java.io.File(dir,"quote' dollar\u0024 semicolon;file.txt")
            val payload=android.util.Base64.encodeToString("hello cloud".toByteArray(),android.util.Base64.NO_WRAP)
            assertEquals(0,execute("write",JSONObject().put("path",file.path).put("data",payload)).first)
            val read=execute("read",JSONObject().put("path",file.path)); assertEquals(0,read.first); assertEquals(payload,JSONObject(read.second).getString("data"))
            val target=java.io.File(dir,"renamed.txt")
            assertEquals(0,execute("rename",JSONObject().put("path",file.path).put("target",target.path)).first)
            val list=execute("list",JSONObject().put("path",dir.path)); assertEquals(1,JSONObject(list.second).getJSONArray("entries").length())
            assertEquals(0,execute("delete",JSONObject().put("path",target.path)).first)
        } finally {dir.deleteRecursively()}
    }
    @Test fun fullSizeUploadUsesChunksBelowLinuxArgumentLimit() {
        val dir=kotlin.io.path.createTempDirectory("pc-chunks").toFile()
        try {
            val file=java.io.File(dir,"512k.bin"); val bytes=ByteArray(CloudPcTools.LIMIT) { (it%251).toByte() }
            for(offset in bytes.indices step 32768) {
                val end=offset+32768
                val args=JSONObject().put("path",file.path).put("transfer","abc-123").put("offset",offset).put("final",end==bytes.size)
                    .put("data",android.util.Base64.encodeToString(bytes.copyOfRange(offset,end),android.util.Base64.NO_WRAP))
                assertEquals(0,execute("write_chunk",args).first)
                if(end<bytes.size) assertFalse(file.exists())
            }
            assertArrayEquals(bytes,file.readBytes())
        } finally {dir.deleteRecursively()}
    }
    @Test fun oversizedAndSecretFilesFailClearly() {
        val dir=kotlin.io.path.createTempDirectory("pc-limit").toFile()
        try {
            val file=java.io.File(dir,"large"); java.io.RandomAccessFile(file,"rw").use { it.setLength(CloudPcTools.LIMIT+1L) }
            val tooLarge=execute("read",JSONObject().put("path",file.path)); assertNotEquals(0,tooLarge.first); assertTrue(tooLarge.second.contains("512 KiB"))
            val secret=execute("read",JSONObject().put("path",java.io.File(dir,".env").path)); assertNotEquals(0,secret.first); assertTrue(secret.second.contains("Protected secret"))
        } finally {dir.deleteRecursively()}
    }
    @Test fun realLinuxMonitoringAndProtectedProcessKill() {
        val data=execute("monitor",JSONObject()); assertEquals(0,data.first)
        val snapshot=JSONObject(data.second); assertTrue(snapshot.getDouble("cpu_percent") in 0.0..100.0); assertTrue(snapshot.getLong("ram_total")>0); assertTrue(snapshot.getJSONArray("processes").length()>0)
        assertNotEquals(0,execute("kill",JSONObject().put("pid",1).put("start","0")).first)
        val p=ProcessBuilder("python3","-c","import os,time; print(os.getpid(),flush=True); time.sleep(30)").start()
        val pid=p.inputStream.bufferedReader().readLine().toLong()
        try {
            val stat=java.io.File("/proc/${pid}/stat").readText(); val start=stat.substringAfterLast(") ").split(" ")[19]
            assertNotEquals(0,execute("kill",JSONObject().put("pid",pid).put("start","wrong")).first)
            assertEquals(0,execute("kill",JSONObject().put("pid",pid).put("start",start)).first)
            assertTrue(p.waitFor(3,java.util.concurrent.TimeUnit.SECONDS))
        } finally {p.destroyForcibly()}
    }
}
