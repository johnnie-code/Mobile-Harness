package com.jarves.mh.cloudpc

import android.graphics.Bitmap
import android.util.Base64
import com.jarves.mh.capabilities.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** One provider for native MCP and the mh shell bridge. No credentials enter tool results. */
class CloudPcToolProvider(private val api: CloudPcApi) {
    @Volatile private var snapshot = JSONObject()
    private fun supports(feature: String) = feature.isEmpty() || snapshot.optJSONObject("features")?.optBoolean(feature)==true
    fun install(registry: CapabilityRegistry) {
        registry.refreshTools = {
            snapshot=withContext(Dispatchers.IO) { try { api.status() } catch(_: Exception) { JSONObject() } }
        }
        fun tool(name: String, feature: String, description: String, vararg fields: Pair<String,String>, run: suspend (JSONObject)->Any) {
            val schema=CapabilityRegistry.schema(*fields)
            if(name in listOf("write_file","upload")) schema.getJSONObject("properties").getJSONObject("data").put("minLength",0)
            registry.register(Capability("cloudpc_$name", "$description Shared persistent Linux Cloud PC; paths are on /data/workspace, not the phone. Failures include the server reason; check status before retrying. Commands are asynchronous: retain job_id and poll with since=cursor. Screenshots are real display pixels.", schema, visible={ supports(feature) }, execute={ p ->
                withContext(Dispatchers.IO) {
                    val status=api.status()
                    check(feature.isEmpty() || status.optJSONObject("features")?.optBoolean(feature)==true) { "Cloud PC feature $feature unavailable: ${status.optString("state")}; ${status.optString("last_error")}" }
                    run(p)
                }
            }))
        }
        tool("status","","Read machine state, features and failure reason.") { api.status() }
        for(action in listOf("start","stop")) tool(action,"","${action.replaceFirstChar { it.uppercase() }} the shared machine. Stop interrupts all agents and viewers.") { api.control(action) }
        tool("exec","agent_exec","Submit cmd, or poll job_id with since cursor. Poll returns ordered stdout/stderr chunks; append each once. Never resubmit a running job.","cmd?" to "string","job_id?" to "string","since?" to "string","cwd?" to "string","timeout_ms?" to "integer","env?" to "object","tty?" to "boolean") { p ->
            if(p.has("job_id")) { require(!p.has("cmd")); api.job(p.getString("job_id"),p.optString("since")) }
            else { require(p.has("cmd") && !p.has("since")); require(!p.has("timeout_ms") || p.getLong("timeout_ms") in 1..3600000); api.exec(JSONObject(p.toString()).put("cwd",p.optString("cwd","/data/workspace"))) }
        }
        for((name,op) in listOf("read_file" to "read","download" to "read","list_files" to "list","write_file" to "write","upload" to "write")) {
            val write=op=="write"
            val fields=mutableListOf("path" to "string"); if(write) fields.add("data" to "string")
            tool(name,"agent_exec","${if(write) "Write base64 data to" else "Read"} a remote ${if(op=="list") "directory (500 entries maximum)" else "file (512 KiB maximum)"}. Read/download return base64. Upload/write accept at most 32 KiB per call; larger files use cloudpc_exec. Protected secret paths fail.",*fields.toTypedArray()) { p ->
                path(p.getString("path"))
                if(write) require(Base64.decode(p.getString("data"),Base64.DEFAULT).size<=32768) { "Tool upload exceeds 32 KiB; use bounded chunk jobs" }
                utility(op,p)
            }
        }
        tool("processes","agent_exec","Read real CPU/RAM/disk and processes. Use returned pid and start identity for kill.") { utility("monitor",JSONObject()) }
        tool("kill","agent_exec","Send SIGTERM to an owned process after verifying its start identity; never kills a different reused PID.","pid" to "integer","start" to "string") { utility("kill",it) }
        tool("screenshot","desktop","Capture a complete real PNG framebuffer, base64 encoded. Does not stop the desktop or agents.") { desktop(null) }
        tool("desktop_input","desktop","Send pointer (x,y,buttons RFB mask), key (X11 key,down), or scroll (dx,dy,x,y) to the shared real desktop. Coordinates are framebuffer pixels. Send pointer release explicitly.","event" to "object") { p ->
            val e=p.getJSONObject("event")
            val fields=when(e.getString("type")) {
                "pointer" -> arrayOf("x" to "integer","y" to "integer","buttons" to "integer")
                "key" -> arrayOf("key" to "integer","down" to "boolean")
                "scroll" -> arrayOf("dx" to "integer","dy" to "integer","x" to "integer","y" to "integer")
                else -> error("Unsupported desktop input type")
            }
            CapabilityRegistry.validate(e,CapabilityRegistry.schema("type" to "string",*fields))
            if(e.has("buttons")) require(e.getInt("buttons") in 0..7)
            desktop(e)
        }
    }
    private fun path(value: String) { require(value.startsWith("/data/workspace/") || value=="/data/workspace") { "Use an absolute path on /data/workspace" } }
    private suspend fun utility(operation: String, args: JSONObject): JSONObject {
        val id=api.exec(JSONObject().put("cmd",CloudPcTools.command(operation,args)).put("cwd","/data/workspace").put("timeout_ms",30000)).getString("job_id")
        var cursor=""; val output=StringBuilder(); val errors=StringBuilder()
        repeat(60) {
            val job=api.job(id,cursor); cursor=job.get("cursor").toString()
            check(!job.optBoolean("truncated")) { "Job $id truncated; narrow the operation" }
            val chunks=job.getJSONArray("chunks")
            for(i in 0 until chunks.length()) { val c=chunks.getJSONObject(i); (if(c.getString("stream")=="stdout") output else errors).append(c.getString("data")) }
            check(output.length+errors.length<=1500000) { "Job $id exceeds output limit" }
            if(job.getString("state") in listOf("completed","failed","cancelled")) {
                check(job.getString("state")=="completed" && job.optInt("exit_code",-1)==0) { "Job $id ${job.getString("state")}: ${errors.take(300)}" }
                return JSONObject(output.toString())
            }
            delay(500)
        }
        error("Job $id still running; poll cloudpc_exec with job_id and since=$cursor. Do not resubmit.")
    }
    private fun desktop(input: JSONObject?): JSONObject {
        val frames=LinkedBlockingQueue<JSONObject>(512); val buffer=PcFramebuffer()
        val socket=api.socket("desktop","tool-${UUID.randomUUID()}",{ check(frames.offer(it)) { "Desktop frame queue overflow" } },{ if(it.startsWith("Disconnected") || it.startsWith("Invalid")) frames.offer(JSONObject().put("type","disconnected").put("reason",it)) })
        try {
            var coverage: java.util.BitSet?=null; var width=0; var height=0
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12)
            while(System.nanoTime()<deadline) {
                val f=frames.poll(500,TimeUnit.MILLISECONDS) ?: continue
                check(f.optString("type")!="disconnected") { f.optString("reason","Desktop disconnected") }
                val bitmap=buffer.apply(f)
                if(f.optString("type") in listOf("connected","resolution")) {
                    width=f.getInt("width"); height=f.getInt("height"); coverage=java.util.BitSet(width*height)
                    if(input!=null) { check(socket.send(input)) { "Desktop input not delivered" }; return JSONObject().put("queued",true) }
                }
                if(bitmap!=null) {
                    val rects=f.getJSONArray("rects"); val covered=requireNotNull(coverage)
                    for(i in 0 until rects.length()) { val r=rects.getJSONObject(i); for(y in r.getInt("y") until r.getInt("y")+r.getInt("height")) covered.set(y*width+r.getInt("x"),y*width+r.getInt("x")+r.getInt("width")) }
                    if(covered.cardinality()==width*height) {
                        val png=ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.PNG,100,png)
                        check(png.size()<=5*1024*1024) { "Screenshot exceeds 5 MiB; reduce display resolution" }
                        return JSONObject().put("mime_type","image/png").put("width",width).put("height",height).put("data",Base64.encodeToString(png.toByteArray(),Base64.NO_WRAP))
                    }
                }
            }
            error("No complete desktop frame within 12 seconds; reconnect and check Cloud PC status")
        } finally { socket.send(JSONObject().put("type","detach")); socket.close() }
    }
}
