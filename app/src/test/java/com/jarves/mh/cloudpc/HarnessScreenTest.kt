package com.jarves.mh.cloudpc

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class HarnessScreenTest {
    @get:Rule val compose=createComposeRule()
    @Test fun sessionScreenExposesModelBindingHistoryAndDisabledStart() {
        val model=HarnessSessions(RuntimeEnvironment.getApplication())
        compose.setContent { MaterialTheme { HarnessSessionScreen(model.agents.first(),model) } }
        compose.onNodeWithText("Model ID (blank = agent default)").assertExists()
        compose.onNodeWithText("NEX project: None").assertExists()
        compose.onNodeWithText("History").assertExists()
        compose.onNodeWithText("Start").assertIsNotEnabled()
        compose.onNodeWithText("Stop").assertIsNotEnabled()
    }
    @Test fun allCatalogAgentsHaveScreenIdentitiesAndUnknownsStayUnknown() {
        val agents=harnessAgents(CloudCliCatalog.load(RuntimeEnvironment.getApplication()))
        assertEquals(18,agents.size)
        assertEquals(18,agents.map {it.id}.distinct().size)
        assertTrue(agents.filter {it.id in setOf("mirror","ob-1","antigravity-cli")}.none {it.verified})
    }
}
