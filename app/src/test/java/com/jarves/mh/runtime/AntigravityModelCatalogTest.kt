package com.jarves.mh.runtime

import org.junit.Assert.*
import org.junit.Test

class AntigravityModelCatalogTest {
    @Test fun headingsAndProseNeverBecomeSelectableModelIds() {
        assertEquals(listOf("gemini-3.1-pro-low","claude-sonnet-4-6"),parseAntigravityModels("""
            Available models:
            model name
            gemini-3.1-pro-low   Gemini 3.1 Pro
            - claude-sonnet-4-6
            gemini-3.1-pro-low
            Refresh to see more
        """.trimIndent()))
        assertTrue(parseAntigravityModels("Please sign in first").isEmpty())
    }
}
