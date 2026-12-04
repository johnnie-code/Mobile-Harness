package com.jarves.mh.instructions

import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class AgentContextStoreTest {
    private val context get()=RuntimeEnvironment.getApplication()
    @Before fun reset() {File(context.filesDir,"agent-context").deleteRecursively();context.getSharedPreferences("agent-context",0).edit().clear().commit()}
    @Test fun managedBlocksPreserveUserTextAndDoNotDuplicate() {
        val original="# My own config\nKeep this.\n"
        val first=ManagedInstructions.merge(original,"## USER.md\nCall me Alex.")
        assertTrue(first.startsWith(original))
        assertEquals(first,ManagedInstructions.merge(first,"## USER.md\nCall me Alex."))
        val changed=ManagedInstructions.merge(first,"Replacement")
        assertTrue(changed.startsWith(original));assertFalse(changed.contains("Call me"));assertTrue(changed.contains("Replacement"))
        assertEquals(original,ManagedInstructions.merge(changed,""))
        assertEquals("No final newline",ManagedInstructions.merge(ManagedInstructions.merge("No final newline","Rule"),""))
    }
    @Test fun duplicateBlocksAreConsolidated() {
        val block="${ManagedInstructions.START}\nold\n${ManagedInstructions.END}"
        val merged=ManagedInstructions.merge("$block\nuser\n$block","new")
        assertEquals(1,Regex(ManagedInstructions.START).findAll(merged).count());assertTrue(merged.contains("user"));assertFalse(merged.contains("old"))
    }
    @Test fun malformedMarkerRefusesToDestroyOwnerFiles() {
        listOf("user\n${ManagedInstructions.START}\nkeep", "user\n${ManagedInstructions.END}").forEach { text ->
            assertThrows(IllegalArgumentException::class.java) {ManagedInstructions.merge(text,"new")}
        }
    }
    @Test fun versionsStoreContentAndCanBeRestoredWithoutLosingHistory() {
        val store=AgentContextStore(context)
        store.save("USER.md","First");store.save("USER.md","Second");store.save("USER.md","Second")
        assertEquals(2,store.versions("USER.md").size)
        assertEquals(setOf("First","Second"),store.versions("USER.md").map {it.readText()}.toSet())
        store.save("USER.md","First");assertEquals(3,store.versions("USER.md").size)
        assertThrows(IllegalArgumentException::class.java) {store.save("../anything","bad")}
    }
    @Test fun skillEnablementIsPerAgentAndProjectAndDefaultsOff() {
        val store=AgentContextStore(context)
        store.importSkill("Testing","Run tests")
        store.importSkill("Deploy","Use staging", "project-a")
        val global=store.skills("project-a").single {it.scope=="global"}
        val local=store.skills("project-a").single {it.scope!="global"}
        assertFalse(store.enabled("claude-code",global));assertEquals("",store.prompt("claude-code","project-a"))
        store.toggle("claude-code",global,true);store.toggle("claude-code",local,true)
        assertTrue(store.prompt("claude-code","project-a").contains("Use staging"))
        assertFalse(store.prompt("claude-code","project-b").contains("Use staging"))
        assertEquals("",store.prompt("codex","project-a"))
        store.toggle("claude-code",global,false);assertFalse(store.prompt("claude-code","project-a").contains("Run tests"))
    }
    @Test fun globalInstructionsAreWrittenEvenWhenToolsAreDisabledAndReasserted() {
        val root=File(context.cacheDir,"global-instructions-test").apply {deleteRecursively();mkdirs()}
        val file=File(root,"root/.claude/CLAUDE.md").apply {parentFile!!.mkdirs();writeText("User owned\n")}
        val store=AgentContextStore(context);store.save("USER.md","Call me Sam");store.save("AGENTS.md","Test changes")
        com.jarves.mh.capabilities.AgentToolAccess.prepare(context,"claude",root)
        val content=file.readText();assertTrue(content.startsWith("User owned\n"));assertTrue(content.contains("Call me Sam"))
        com.jarves.mh.capabilities.AgentToolAccess.prepare(context,"claude",root);assertEquals(content,file.readText())
        file.writeText("User owned\n");store.prepareGlobalFiles(root);assertEquals(content,file.readText())
        assertTrue(File(root,"root/.codex/AGENTS.md").readText().contains("Test changes"))
        val prompt=store.prompt("any-agent",null);assertTrue(prompt.indexOf("global/USER.md")<prompt.indexOf("global/AGENTS.md"))
    }
    @Test fun globalTargetsSharePrecedenceAndClearingPreservesUnmanagedBytes() {
        val root=File(context.cacheDir,"global-targets").apply {deleteRecursively();mkdirs()}
        val paths=listOf("root/.claude/CLAUDE.md","root/.codex/AGENTS.md","root/.config/mimocode/AGENTS.md","root/.AGENTS.md")
        paths.forEach {File(root,it).apply {parentFile!!.mkdirs();writeText("Unmanaged\r\n")}}
        val store=AgentContextStore(context);store.save("USER.md","Owner preference");store.save("AGENTS.md","Global rule")
        store.prepareGlobalFiles(root)
        paths.forEach {val text=File(root,it).readText();assertTrue(text.startsWith("Unmanaged\r\n"));assertTrue(text.contains("USER.md → global AGENTS.md → project AGENTS.md → per-agent"));assertTrue(text.indexOf("## global/USER.md")<text.indexOf("## global/AGENTS.md"))}
        store.save("USER.md","");store.save("AGENTS.md","");store.prepareGlobalFiles(root)
        paths.forEach {assertEquals("Unmanaged\r\n",File(root,it).readText())}
    }
    @Test fun reservedMarkersCannotCorruptNextSynchronization() {
        val store=AgentContextStore(context)
        assertThrows(IllegalArgumentException::class.java) {store.save("USER.md",ManagedInstructions.END)}
        assertEquals("",store.read("USER.md"))
        assertThrows(IllegalArgumentException::class.java) {ManagedInstructions.merge("Unmanaged",ManagedInstructions.START)}
    }
    @Test fun diffShowsBothSavedAndDraftContent() {assertEquals("No changes",ManagedInstructions.diff("same","same"));val diff=ManagedInstructions.diff("old","new");assertTrue(diff.contains("- old"));assertTrue(diff.contains("+ new"))}
}
