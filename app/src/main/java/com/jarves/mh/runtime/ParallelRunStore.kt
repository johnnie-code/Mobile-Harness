package com.jarves.mh.runtime

import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Private recovery journal. Restart never resumes a process or replays an approval. */
internal class ParallelRunStore(private val file: File, private val worktrees: File) {
    @Synchronized fun save(run: ParallelRunSnapshot) {
        val json=JSONObject().put("schema",1).put("id",run.id).put("active",run.active).put("error",run.error)
        run.source?.let {json.put("source",source(it))}
        json.put("tasks",JSONArray().apply {run.tasks.forEach {t -> put(JSONObject()
            .put("id",t.id).put("projectId",t.projectId).put("slug",t.slug).put("prompt",t.prompt)
            .put("status",t.status.name).put("session",t.sessionId).put("output",t.output.takeLast(64_000))
            .put("detail",t.detail).put("error",t.error).apply {t.tree?.let {tree ->
                put("tree",JSONObject().put("path",tree.path.canonicalPath).put("branch",tree.branch).put("source",source(tree.source)))
            }})}})
        val bytes=json.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size<=MAX_BYTES) {"Parallel report exceeds the recovery journal limit."}
        file.parentFile?.mkdirs()
        val atomic=AtomicFile(file)
        val stream=atomic.startWrite()
        try {stream.write(bytes);atomic.finishWrite(stream)} catch(e: Exception) {atomic.failWrite(stream);throw e}
    }
    @Synchronized fun load(): ParallelRunSnapshot {
        val atomic=AtomicFile(file)
        if(!file.exists() && !File(file.path+".bak").exists()) return ParallelRunSnapshot()
        return try {
            val bytes=atomic.openRead().use {input ->
                val buffer=java.io.ByteArrayOutputStream()
                val chunk=ByteArray(8192)
                while(buffer.size()<=MAX_BYTES) {
                    val count=input.read(chunk,0,minOf(chunk.size,MAX_BYTES+1-buffer.size()))
                    if(count<0)break
                    buffer.write(chunk,0,count)
                }
                buffer.toByteArray()
            }
            require(bytes.size<=MAX_BYTES)
            val json=JSONObject(String(bytes,Charsets.UTF_8));require(json.getInt("schema")==1)
            val id=json.getString("id");require(id.isEmpty() || id.matches(Regex("[a-z0-9][a-z0-9-]{0,39}")))
            val items=json.getJSONArray("tasks");require(items.length()<=3)
            val tasks=(0 until items.length()).map {i ->
                val t=items.getJSONObject(i);val n=i+1
                require(t.getString("id")=="$id-task-$n" && t.getString("projectId")=="parallel/$id/task-$n" && t.getString("slug")=="parallel-$id-$n")
                val status=ParallelTaskStatus.valueOf(t.getString("status"))
                val terminal=status in setOf(ParallelTaskStatus.COMPLETED,ParallelTaskStatus.FAILED,ParallelTaskStatus.CANCELLED,ParallelTaskStatus.INTERRUPTED)
                val tree=t.optJSONObject("tree")?.let {v ->
                    val path=File(v.getString("path")).canonicalFile
                    require(path.toPath().startsWith(worktrees.canonicalFile.toPath()) && path==File(worktrees,"$id/task-$n").canonicalFile)
                    val branch=v.getString("branch");require(branch=="mh/subagents/$id/task-$n")
                    WorktreeActions.TaskTree(path,branch,readSource(v.getJSONObject("source")))
                }
                ParallelTask(t.getString("id"),t.getString("projectId"),t.getString("slug"),t.getString("prompt").also {require(it.length<=32_000)},tree,
                    if(terminal)status else ParallelTaskStatus.INTERRUPTED,t.optString("session"),t.optString("output").takeLast(64_000),
                    if(terminal)t.optString("detail") else "Interrupted · worktree retained",
                    if(terminal)t.optString("error") else "The app restarted before completion was confirmed. Review the retained files; no task or permission was resumed.")
            }
            ParallelRunSnapshot(id,false,json.optJSONObject("source")?.let(::readSource),tasks,
                if(json.optBoolean("active") && tasks.isEmpty())"The app restarted before tasks were launched. No runtime was resumed. You can start a new run." else json.optString("error"))
        } catch(_: Exception) {
            // Keep the unreadable journal and every worktree for manual recovery.
            ParallelRunSnapshot(error="Couldn’t read the saved parallel report. Worktrees are retained in ${worktrees.path}. Open the project terminal to inspect them before starting another run.")
        }
    }
    private fun source(value: WorktreeActions.Source)=JSONObject().put("head",value.head).put("branch",value.branch)
    private fun readSource(value: JSONObject)=WorktreeActions.Source(value.getString("head"),value.getString("branch"))
    private companion object {const val MAX_BYTES=2_000_000}
}
