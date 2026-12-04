package com.jarves.mh.nex

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject
import org.json.JSONArray

class NexStoreTest {
    @get:Rule val temp=TemporaryFolder()
    private fun data(title: String)=JSONObject().put("title",title)
    @Test fun crudSearchAndRestart() {
        val file=temp.newFolder().resolve("nex.json");val store=NexStore(file)
        NexStore.kinds.forEach { kind ->
            val row=store.save(kind,data("Kotlin $kind").put("body","offline **note**"))
            assertTrue(row.getLong("createdAt")>0)
            assertEquals(row.toString(),NexStore(file).get(kind,row.getString("id")).toString())
            assertEquals(1,store.list(kind,"OFFLINE").size)
            store.save(kind,JSONObject().put("id",row.getString("id")).put("title","Edited"))
            assertEquals("Edited",store.get(kind,row.getString("id")).getString("title"))
            store.delete(kind,row.getString("id")); assertTrue(NexStore(file).list(kind).isEmpty())
        }
        assertEquals(1,JSONObject(file.readText()).getInt("schemaVersion"))
    }
    @Test fun triageMovesOneCaptureWithoutLosingBody() {
        val file=temp.newFolder().resolve("nex.json"); val store=NexStore(file)
        val capture=store.save("inbox",data("Idea").put("body","details"))
        val note=store.convert(capture.getString("id"),"notes")
        assertTrue(NexStore(file).list("inbox").isEmpty())
        assertEquals("details",NexStore(file).get("notes",note.getString("id")).getString("body"))
        assertTrue(runCatching { store.convert(capture.getString("id"),"tasks") }.isFailure)
        assertTrue(store.list("tasks").isEmpty())
    }
    @Test fun validatesFieldsAndProjectLinksAndUnlinksOnDelete() {
        val store=NexStore(temp.newFolder().resolve("nex.json"))
        listOf(data(""),data("x").put("priority",4),data("x").put("dueAt",-1),data("x").put("status","invalid"),data("x").put("projectId","missing"),data("x").put("unexpected",true)).forEach { assertTrue(runCatching { store.save("tasks",it) }.isFailure) }
        val p=store.save("projects",data("Project"));val n=store.save("notes",data("Note").put("projectId",p.getString("id")))
        store.save("projects",JSONObject().put("id",p.getString("id")).put("noteIds",JSONArray().put(n.getString("id"))))
        store.delete("notes",n.getString("id"));assertEquals(0,store.get("projects",p.getString("id")).getJSONArray("noteIds").length())
        store.save("tasks",data("Task").put("projectId",p.getString("id")))
        store.delete("projects",p.getString("id"));assertFalse(store.list("tasks").single().has("projectId"))
    }
    @Test fun migratesVersionZeroAndRejectsFutureWithoutOverwriting() {
        val file=temp.newFile();file.writeText("""{"notes":[{"id":"old","title":"Legacy"}]}""")
        val store=NexStore(file);assertEquals("Legacy",store.get("notes","old").getString("title"))
        store.save("notes",data("New"));assertEquals(1,JSONObject(file.readText()).getInt("schemaVersion"))
        file.writeText("""{"schemaVersion":99,"notes":[]}""");val before=file.readText()
        assertTrue(runCatching {store.save("notes",data("No"))}.isFailure);assertEquals(before,file.readText())
    }
    @Test fun damagedFileIsPreserved() {
        val file=temp.newFile();file.writeText("{bad")
        assertTrue(runCatching {NexStore(file).save("inbox",data("x"))}.isFailure);assertEquals("{bad",file.readText())
        listOf("""{"schemaVersion":"bad"}""", """{"notes":{}}""").forEach { broken ->
            file.writeText(broken);assertTrue(runCatching {NexStore(file).save("notes",data("x"))}.isFailure);assertEquals(broken,file.readText())
        }
    }
    @Test fun backupMergePreservesNewerItemsAndRemapsCodeProjects() {
        val original=temp.newFolder().resolve("original.json");val store=NexStore(original)
        store.save("projects",data("Idea").put("codeProjectId","old-code"))
        val target=temp.newFolder().resolve("restored.json");val restored=NexStore(target)
        restored.save("notes",data("Local note"));restored.mergeBackup(original,mapOf("old-code" to "new-code"))
        assertEquals("new-code",NexStore(target).list("projects").single().getString("codeProjectId"))
        assertEquals(1,restored.list("notes").size)
        restored.mergeBackup(original);assertEquals(1,restored.list("projects").size)
    }
}
