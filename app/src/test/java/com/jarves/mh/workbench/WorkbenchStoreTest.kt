package com.jarves.mh.workbench

import com.jarves.mh.model.Project
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WorkbenchStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private fun store() = WorkbenchStore(java.io.File(folder.root, "workbench/presentation.json"))

    @Test fun missingMetadataStartsEmpty() { assertEquals(WorkbenchData(), store().load()) }
    @Test fun favoritesAndUnicodePromptsSurviveNewStoreInstance() {
        val saved = WorkbenchData(setOf("retained-project", "deleted-project"), listOf(SavedPrompt("prompt", "检查", "Review λ and العربية\nSecond line")))
        store().save(saved)
        assertEquals(saved, store().load())
        assertFalse(java.io.File(folder.root, "workbench/presentation.json.tmp").exists())
    }
    @Test fun editingAndDeletingPromptsPreservesFavorites() {
        val initial = WorkbenchData(setOf("project"), listOf(SavedPrompt("a", "Review", "Initial"), SavedPrompt("b", "Plan", "Plan it")))
        store().save(initial)
        val edited = store().load().copy(prompts = listOf(initial.prompts[0].copy(body = "Edited")))
        store().save(edited)
        assertEquals(edited, store().load())
    }
    @Test fun invalidPromptCannotReplacePreviousData() {
        val original = WorkbenchData(prompts = listOf(SavedPrompt("id", "Valid", "Body")))
        store().save(original)
        assertThrows(IllegalArgumentException::class.java) { store().save(original.copy(prompts = listOf(SavedPrompt("id", "", "Body")))) }
        assertEquals(original, store().load())
    }
    @Test fun promptLimitsAndDuplicateIdsAreEnforced() {
        val prompt = SavedPrompt("id", "a".repeat(100), "b".repeat(16000))
        store().save(WorkbenchData(prompts = listOf(prompt)))
        for (bad in listOf(listOf(prompt.copy(title = "a".repeat(101))), listOf(prompt.copy(body = "b".repeat(16001))), listOf(prompt,prompt), (0..100).map { prompt.copy(id = it.toString()) })) {
            assertThrows(IllegalArgumentException::class.java) { store().save(WorkbenchData(prompts = bad)) }
        }
        assertEquals(listOf(prompt), store().load().prompts)
    }
    @Test fun corruptMetadataIsNeverOverwritten() {
        val file = java.io.File(folder.root, "corrupt.json").apply { writeText("{broken") }
        val store = WorkbenchStore(file)
        assertThrows(Exception::class.java) { store.load() }
        assertThrows(Exception::class.java) { store.save(WorkbenchData()) }
        assertEquals("{broken", file.readText())
    }
    @Test fun futureSchemaIsNeverOverwritten() {
        val original = "{\"schema\":2,\"favorites\":[],\"prompts\":[]}"
        val file = java.io.File(folder.root, "future.json").apply { writeText(original) }
        assertThrows(IllegalArgumentException::class.java) { WorkbenchStore(file).save(WorkbenchData()) }
        assertEquals(original, file.readText())
    }
    @Test fun multiWordSearchMatchesAcrossFieldsWithoutChangingSource() {
        val projects = listOf(Project(id="1",name="Weather",description="Forecast",language="Kotlin"), Project(id="2",name="Weather Web",description="Forecast",language="JS"))
        assertEquals(listOf(projects[0]), selectProjects(projects, "  WEATHER kotlin ", emptySet(), false, ProjectOrder.RECENT))
        assertEquals(2, projects.size)
    }
    @Test fun favoriteFilterAndDeterministicOrdering() {
        val projects = listOf(Project(id="b",name="Zulu",description="",language="",updatedAtMillis=20), Project(id="a",name="Alpha",description="",language="",updatedAtMillis=10))
        assertEquals(listOf("b","a"), selectProjects(projects,"",emptySet(),false,ProjectOrder.RECENT).map {it.id})
        assertEquals(listOf("a","b"), selectProjects(projects,"",emptySet(),false,ProjectOrder.NAME).map {it.id})
        assertEquals(listOf("a"), selectProjects(projects,"",setOf("a","missing"),true,ProjectOrder.RECENT).map {it.id})
        assertTrue(selectProjects(projects,"absent",emptySet(),false,ProjectOrder.NAME).isEmpty())
    }
}
