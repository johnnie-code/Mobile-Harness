package com.jarves.mh.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.model.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AgentSetupScreenTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var renderedView: android.view.View
    private val schema=agentSetupSchema("pi","Pi","Local coding agent","Anthropic API key")
    private fun shot(name: String) {
        compose.waitForIdle()
        compose.runOnIdle {
            val view=renderedView.rootView
            val bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            val file=java.io.File("../proof/agent-setup/$name.png").canonicalFile
            file.parentFile.mkdirs();file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun keylessAgentShowsReadyAndSavesWithoutCredential() {
        var saved=false
        val keyless=agentSetupSchema("free-code","Free-code","Free.ai coding tasks",requiresKey=false)
        compose.setContent {MaterialTheme {AgentSetupForm(keyless,emptyMap(),onChange={_,_->},onBack={},onSave={saved=true})}}
        compose.onNodeWithText("Ready").assertExists()
        compose.onNodeWithText("No account credentials are required. Save to prepare this agent's runtime.").assertExists()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithText("Save and use agent").assertIsEnabled().performClick()
        assertTrue(saved)
    }
    @Test fun emptyAndPartialSetupCannotSave() {
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current; MaterialTheme {AgentSetupForm(schema,mapOf("model" to "claude-sonnet-4-6"),onChange={_,_->},onBack={},onSave={fail("Invalid config saved")})} }
        compose.onNodeWithText("Save and use agent").assertIsNotEnabled()
        compose.onNodeWithText("Needs setup · 1 item").assertExists()
        compose.onNodeWithText("Anthropic API key is required").assertExists();shot("empty")
    }
    @Test fun validSetupSavesOnlyOnExplicitPrimaryAction() {
        var saved=false
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current;MaterialTheme {AgentSetupForm(schema,mapOf("secret" to "key","model" to "claude-sonnet-4-6"),onChange={_,_->},onBack={},onSave={saved=true})} }
        assertFalse(saved)
        compose.onNodeWithText("Save and use agent").assertIsEnabled().performClick()
        assertTrue(saved)
    }
    @Test fun savingDisablesRepeatedSubmission() {
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current;MaterialTheme {AgentSetupForm(schema,mapOf("secret" to "key","model" to "claude-sonnet-4-6"),saving=true,onChange={_,_->},onBack={},onSave={})} }
        compose.onNodeWithText("Saving…").assertIsNotEnabled();shot("saving")
    }
    @Test fun saveErrorKeepsRetryAvailableAndExplainsRecovery() {
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current;MaterialTheme {AgentSetupForm(schema,mapOf("secret" to "key","model" to "claude-sonnet-4-6"),error="Couldn’t save setup. Try again.",onChange={_,_->},onBack={},onSave={})} }
        compose.onNodeWithText("Couldn’t save setup. Try again.").assertExists();shot("save-error")
        compose.onNodeWithText("Save and use agent").assertIsEnabled()
    }
    @Test fun cardOpensItsSetupWithoutSelectingTheAgent() {
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val model=MainViewModel(app)
        val previous=model.state.value.guestAgentId ?: model.state.value.agentKind.stableId
        compose.setContent {
            val state by model.state.collectAsState()
            KageTheme(com.jarves.mh.ui.theme.AppThemeMode.DARK) {
                KageHome(state,model,androidx.compose.foundation.lazy.rememberLazyListState(),initialDestination="Agents",restoreLastChat=false) {}
            }
        }
        compose.onNodeWithTag("agent-list").performScrollToNode(hasTestTag("agent:pi"))
        compose.onNodeWithTag("agent:pi").performClick()
        compose.onNodeWithText("Agent setup").assertExists()
        compose.onNodeWithText("Save and use agent").assertIsNotEnabled()
        assertEquals("pi",model.state.value.agentSetupId)
        assertEquals(previous,model.state.value.guestAgentId ?: model.state.value.agentKind.stableId)
    }
    @Test fun savedConfigurationHasConfirmation() {
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current;MaterialTheme {AgentSetupForm(schema,mapOf("secret" to "key","model" to "claude-sonnet-4-6"),saved=true,onChange={_,_->},onBack={},onSave={})} }
        compose.onNodeWithText("Saved").assertIsNotEnabled();shot("saved")
    }
}
