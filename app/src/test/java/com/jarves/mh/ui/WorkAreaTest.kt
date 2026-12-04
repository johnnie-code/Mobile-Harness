package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class WorkAreaTest {
    @Test fun everyTopLevelAreaHasAnEntryInItsOwnGroup() {
        WorkArea.entries.forEach { assertEquals(it,workArea(workAreaDestination(it))) }
    }
    @Test fun workspaceAndResumeBelongToWorkRegardlessOfActiveTool() {
        assertEquals(WorkArea.WORK,workArea("Chat"));assertEquals(WorkArea.WORK,workArea("Overview"))
    }
    @Test fun importsAndProjectCreationStayWithTheLibrary() {
        listOf("Projects","New project","Library").forEach {assertEquals(WorkArea.LIBRARY,workArea(it))}
    }
    @Test fun operationalDestinationsStayWithTools() {
        listOf("Agents","Cloud PC","NEX","Activity").forEach {assertEquals(WorkArea.TOOLS,workArea(it))}
        assertEquals(WorkArea.YOU,workArea("Settings"))
    }
}
