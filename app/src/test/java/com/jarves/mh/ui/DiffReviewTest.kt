package com.jarves.mh.ui

import com.jarves.mh.model.*
import org.junit.Assert.*
import org.junit.Test

class DiffReviewTest {
    private val before=DiffLine(DiffLineType.DELETION,"old",3,null)
    private val after=DiffLine(DiffLineType.ADDITION,"new",null,3)
    private val change=ChangeItem("src/a.kt",1,1,listOf(before,after))
    @Test fun hunkBoundariesUseActualOmittedContextMarkers() {
        val other=DiffLine(DiffLineType.ADDITION,"second",null,50)
        val hunks=DiffReview.hunks(change.copy(diffLines=change.diffLines+DiffLine(DiffLineType.INFO,"… unchanged …")+other))
        assertEquals(2,hunks.size);assertEquals(listOf(before,after),hunks.first().lines)
        assertTrue(hunks.last().range.contains("50"))
    }
    @Test fun infoBinaryAndUnchangedPreviewsNeverInventHunks() {
        assertTrue(DiffReview.hunks(change.copy(binary=true)).isEmpty())
        assertTrue(DiffReview.hunks(change.copy(diffLines=listOf(DiffLine(DiffLineType.INFO,"Too large")))).isEmpty())
        assertTrue(DiffReview.hunks(change.copy(diffLines=listOf(DiffLine(DiffLineType.CONTEXT,"same",1,1)))).isEmpty())
    }
    @Test fun commentCarriesActualSnapshotLinesIdentityAndOwnerFeedback() {
        val hunk=DiffReview.hunks(change).single()
        val prompt=DiffReview.comment(change,hunk,"Please handle null here")
        assertTrue(prompt.contains("File: src/a.kt"));assertTrue(prompt.contains("-old\n+new"))
        assertTrue(prompt.contains(DiffReview.fingerprint(change)));assertTrue(prompt.contains("Please handle null here"))
        assertTrue(prompt.contains("working file may have changed"))
    }
    @Test fun fingerprintChangesForPathLineNumbersAndContent() {
        val original=DiffReview.fingerprint(change)
        assertEquals(original,DiffReview.fingerprint(change.copy()))
        assertNotEquals(original,DiffReview.fingerprint(change.copy(path="src/b.kt")))
        assertNotEquals(original,DiffReview.fingerprint(change.copy(diffLines=listOf(before,after.copy(newLine=4)))))
        assertNotEquals(original,DiffReview.fingerprint(change.copy(diffLines=listOf(before,after.copy(text="newer")))))
    }
    @Test fun emptyOversizedOrUnrelatedHunkFeedbackIsRefused() {
        val hunk=DiffReview.hunks(change).single()
        assertThrows(IllegalArgumentException::class.java) {DiffReview.comment(change,hunk," ")}
        assertThrows(IllegalArgumentException::class.java) {DiffReview.comment(change,hunk,"a".repeat(4001))}
        assertThrows(IllegalArgumentException::class.java) {DiffReview.comment(change,ReviewHunk(listOf(after)),"Do it")}
    }
}
