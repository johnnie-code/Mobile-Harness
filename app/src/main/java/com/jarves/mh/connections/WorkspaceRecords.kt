package com.jarves.mh.connections

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Bounded, atomic app-private records, shared by messages, skills, memory, jobs and delivery logs. */
class WorkspaceRecords(private val file: File) {
    @Synchronized fun rows(type: String): List<JSONObject> {
        if(!file.exists()) return emptyList()
        val a=JSONObject(file.readText()).optJSONArray(type) ?: return emptyList()
        return (0 until a.length()).map { JSONObject(a.getJSONObject(it).toString()) }
    }
    @Synchronized fun put(type: String, row: JSONObject) {
        require(row.has("id")); require(row.toString().length<=65536)
        val root=if(file.exists()) JSONObject(file.readText()) else JSONObject()
        root.put(type,JSONArray((rows(type).filterNot { it.optString("id")==row.getString("id") }+row).takeLast(500)))
        write(root)
    }
    @Synchronized fun remove(type: String,id: String) {
        val root=if(file.exists()) JSONObject(file.readText()) else JSONObject()
        root.put(type,JSONArray(rows(type).filterNot { it.optString("id")==id })); write(root)
    }
    private fun write(root: JSONObject) {
        file.parentFile?.mkdirs(); val tmp=File(file.path+".tmp")
        tmp.outputStream().use { it.write(root.toString().toByteArray()); it.fd.sync() }; check(tmp.renameTo(file))
    }
    companion object {
        private val instances=mutableMapOf<String,WorkspaceRecords>()
        @Synchronized fun at(filesDir: File): WorkspaceRecords = instances.getOrPut(filesDir.canonicalPath) { WorkspaceRecords(File(filesDir,"workspace-records.json")) }
    }
}
