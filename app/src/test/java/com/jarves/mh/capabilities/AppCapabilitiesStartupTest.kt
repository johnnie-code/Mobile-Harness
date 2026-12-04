package com.jarves.mh.capabilities

import android.app.Application
import com.jarves.mh.nex.NexStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AppCapabilitiesStartupTest {
    @Before @After fun resetRegistry() {
        AppCapabilities::class.java.getDeclaredField("registry").apply {
            isAccessible = true
            set(null, null)
        }
    }
    private fun start(legacy: Boolean) = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val file = File(app.filesDir, "nex/workspace.json")
        file.parentFile!!.mkdirs()
        if (legacy) file.writeText("""{"inbox":[{"id":"capture","title":"Captured"}],"notes":[{"id":"note","title":"My note","projectId":"idea"}],"projects":[{"id":"idea","title":"My project","codeProjectId":"existing-code","noteIds":["note"]}],"tasks":[{"id":"task","title":"Task","projectId":"idea"}]}""")
        else file.delete()
        val before = if (file.exists()) file.readText() else null
        // Both NexScreen and Settings' AgentToolsContent use this exact builder.
        val registry = AppCapabilities.get(app)
        assertTrue(registry.tools().length() > 20)
        assertTrue(registry.contains("worker.accept_jobs"))
        assertTrue(registry.contains("worker.acceptJobs"))
        val tools = registry.tools()
        for (i in 0 until tools.length()) assertTrue(Regex("^[a-z0-9._-]{1,128}$").matches(tools.getJSONObject(i).getString("name")))
        assertFalse(tools.toString().contains("worker.acceptJobs"))
        assertTrue(registry.invoke("worker.acceptJobs", JSONObject()).getBoolean("ok"))
        assertTrue(registry.invoke("worker.accept_jobs", JSONObject()).getBoolean("ok"))
        val notes = registry.invoke("nex.notes.list", JSONObject())
        assertTrue(notes.toString(), notes.getBoolean("ok"))
        if (legacy) {
            assertEquals(before, file.readText()) // startup must not rewrite user data
            assertEquals("existing-code", NexStore.at(app.filesDir).get("projects", "idea").getString("codeProjectId"))
            NexStore.at(app.filesDir).save("notes", JSONObject().put("title", "New note"))
            assertEquals(1, JSONObject(file.readText()).getInt("schemaVersion"))
            assertEquals("idea", NexStore.at(app.filesDir).get("notes", "note").getString("projectId"))
            assertEquals("note", NexStore.at(app.filesDir).get("projects", "idea").getJSONArray("noteIds").getString(0))
        } else assertFalse(file.exists())
    }
    @Test fun registryStartupWithFreshStore() = start(false)
    @Test fun registryStartupWithLegacyNexItemsAndProjectLinks() = start(true)
}
