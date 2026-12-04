package com.jarves.mh.ui

import com.jarves.mh.runtime.AndroidAction
import com.jarves.mh.model.WorkspaceEntry
import org.junit.Assert.*
import org.junit.Test

class WorkspaceInteractionTest {
    private val folder=WorkspaceEntry("src","src",true,0)
    private val nested=WorkspaceEntry("src/ReaderView.kt","ReaderView.kt",false,1)
    private val readme=WorkspaceEntry("README.md","README.md",false,0)
    private val all=listOf(folder,nested,readme)
    @Test fun reviewSelectionFallsBackWhenTheSelectedFileDisappears() {
        assertEquals("b",reviewPath(listOf("a","b"),"b"))
        assertEquals("a",reviewPath(listOf("a"),"b"))
        assertNull(reviewPath(emptyList(),"b"))
    }
    @Test fun blankSearchPreservesCollapsedTreeAndOriginalOrder() {
        assertEquals(listOf(folder,readme),loadedPathResults(all,listOf(folder,readme),"  "))
    }
    @Test fun searchFindsLoadedChildrenInCollapsedFolders() {
        assertEquals(listOf(nested),loadedPathResults(all,listOf(folder,readme),"reader"))
    }
    @Test fun searchUsesAllWordsCaseInsensitivelyAgainstTheWholePath() {
        assertEquals(listOf(nested),loadedPathResults(all,all,"SRC kt"))
        assertTrue(loadedPathResults(all,all,"src missing").isEmpty())
    }
    @Test fun searchTreatsRegexSyntaxLiterally() {
        assertTrue(loadedPathResults(all,all,".*").isEmpty())
    }
    @Test fun deliveryBuildsWhenNoArtifactExistsRegardlessOfStaleFlags() {
        assertEquals(AndroidAction.BUILD,deliveryAction(false,true,true))
    }
    @Test fun staleArtifactAlwaysBuildsBeforeAttemptingToRun() {
        assertEquals(AndroidAction.BUILD_AND_RUN,deliveryAction(true,true,true))
        assertEquals(AndroidAction.BUILD_AND_RUN,deliveryAction(true,true,false))
    }
    @Test fun currentArtifactRunsOnlyWhenInstalledVersionMatches() {
        assertEquals(AndroidAction.RUN,deliveryAction(true,false,true))
        assertEquals(AndroidAction.INSTALL,deliveryAction(true,false,false))
    }
}
