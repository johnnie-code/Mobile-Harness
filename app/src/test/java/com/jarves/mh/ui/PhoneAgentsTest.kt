package com.jarves.mh.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.runtime.PhoneClis
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class PhoneAgentsTest {
    @get:Rule val compose=createComposeRule()
    @Test fun builtInsLeadAndOnlyGuestAdaptersFollow() {
        assertEquals(listOf("claude-code","antigravity","deepseek-harness","pocketforge"),phoneBuiltIns.map { it.stableId })
        assertTrue(PhoneClis.all.none { it.id in setOf("githook","mirror","ob1","antigravity-cli","kilo") })
        assertEquals(PhoneClis.all.size,PhoneClis.all.map { it.id }.distinct().size)
    }
    @Test fun rowOpensSessionWithoutConfigurationForm() {
        var selected=""
        val cli=PhoneClis.all.first()
        compose.setContent { MaterialTheme { PhoneAgentsScreen(listOf(PhoneAgentRow(cli.id,cli.name,cli.description,"Needs sign-in")),{selected=it}) } }
        compose.onNodeWithText(cli.name).performClick()
        assertEquals(cli.id,selected)
        compose.onNodeWithText("Needs sign-in").assertExists()
        listOf("Model ID","Session UUID","Working directory","NEX project").forEach { compose.onNodeWithText(it,substring=true).assertDoesNotExist() }
    }
}
