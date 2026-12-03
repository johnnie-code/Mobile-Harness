package com.jarves.mh.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.model.*
import com.jarves.mh.ui.theme.AppThemeMode
import com.jarves.mh.network.*
import com.jarves.mh.runtime.*
import kotlinx.coroutines.awaitCancellation
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h800dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AgentSetupToolsTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private fun shot(name: String, dialog: Boolean=false) {
        compose.waitForIdle()
        compose.runOnIdle {
            val root=if(dialog) org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView else view.rootView
            val bitmap=android.graphics.Bitmap.createBitmap(root.width,root.height,android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val file=java.io.File("../proof/delivery/v29/screens/$name.png").canonicalFile
            file.parentFile.mkdirs();file.outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun allFifteenRealSetupRoutesRenderOnSmallPhone() {
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val model=MainViewModel(app)
        var id by mutableStateOf("claude-code")
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {AgentSetupRoute(id,model.state.value,model)}}
        (AgentKind.entries.map {it.stableId}+PhoneAgents.all.map {it.id}).forEach {agent ->
            compose.runOnIdle {id=agent}
            compose.onNodeWithText("Agent setup").assertExists()
            shot("agent-$agent-empty")
        }
    }
    @Test fun modelPickerSearchesRealNamesAndIdsAndReturnsSelection() {
        var chosen=""
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelPicker(
            discover={ModelDiscoveryResult.Success(listOf(DiscoveredModel("provider/a","Alpha",contextTokens=32000),DiscoveredModel("provider/b","Beta")),"Fixture provider /models")},
            onDismiss={},onSelect={chosen=it.id})}}
        compose.onNodeWithText("Alpha").assertExists()
        compose.onNodeWithText("Search names or model ids").performTextInput("BETA")
        compose.onNodeWithText("Alpha").assertDoesNotExist()
        compose.onNodeWithText("Beta").performClick()
        assertEquals("provider/b",chosen)
    }
    @Test fun modelDiscoveryErrorHasDiagnosticsAndRetryFetchesAgain() {
        var attempts=0
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelPicker(discover={
            attempts++
            if(attempts==1) ModelDiscoveryResult.Failure("Rejected","Provider says: token expired")
            else ModelDiscoveryResult.Success(listOf(DiscoveredModel("restored-model")),"/models")
        },onDismiss={},onSelect={})}}
        compose.onNodeWithText("Rejected\nProvider says: token expired").assertExists();shot("model-error",true)
        compose.onNodeWithText("Copy diagnostics").assertExists()
        compose.onNodeWithText("Retry").performClick()
        compose.onAllNodesWithText("restored-model",useUnmergedTree=true).assertCountEquals(2)
        assertEquals(2,attempts)
    }
    @Test fun emptyModelListNeverInventsModels() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelPicker({ModelDiscoveryResult.Success(emptyList(),"/models")},{},{})}}
        compose.onNodeWithText("No models returned. Check this account's access and refresh.").assertExists();shot("model-empty",true)
    }
    @Test fun modelLoadingStateIsRendered() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelPicker({awaitCancellation()},{},{})}}
        compose.onNodeWithText("Loading available models…").assertExists();shot("model-loading",true)
    }
    @Test fun selectedModelIsVisibleAndTypingIsSecondary() {
        var value by mutableStateOf("chosen-model")
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelChoice(value,true,true,{value=it},{ModelDiscoveryResult.Success(emptyList(),"/models")})}}
        compose.onNodeWithText("chosen-model").assertExists()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithText("Advanced: enter model id").performClick()
        compose.onNodeWithText("Model id").assertExists()
    }
    @Test fun googleCodeStepExistsForAnUnselectedAgent() {
        val model=MainViewModel(org.robolectric.RuntimeEnvironment.getApplication())
        val state=model.state.value.copy(antigravityAuth=AntigravityAuthState(AntigravityAuthStatus.AWAITING_CODE,authorizationUrl="https://accounts.google.com/o/oauth2/v2/auth?fixture=1"))
        assertNotEquals("antigravity",state.guestAgentId ?: state.agentKind.stableId)
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {AgentSetupRoute("antigravity",state,model)}}
        compose.onNodeWithText("One-time authorization code").performScrollTo().assertExists()
        compose.onNodeWithText("Paste code from clipboard").performScrollTo().assertExists()
        shot("google-code-step")
    }
    @Test fun googleSignInAndCancellationAreActions() {
        var started=false;var cancelled=false
        var auth by mutableStateOf(AntigravityAuthState(AntigravityAuthStatus.SIGNED_OUT))
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Column(Modifier.verticalScroll(rememberScrollState())) {GoogleAccountSetup(auth,true,false,{started=true},{},{cancelled=true},{})}}}
        compose.onNodeWithText("Sign in with Google").performClick();assertTrue(started);shot("google-signed-out")
        compose.runOnIdle {auth=AntigravityAuthState(AntigravityAuthStatus.STARTING,message="Starting Google sign-in…")}
        compose.onNodeWithText("Cancel sign-in").performClick();assertTrue(cancelled)
    }
    @Test fun googleCodeValidationPreservesInputOnError() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Column(Modifier.verticalScroll(rememberScrollState())) {
            GoogleAccountSetup(AntigravityAuthState(AntigravityAuthStatus.AWAITING_CODE,authorizationUrl="https://accounts.google.com/oauth"),true,false,{},
                {error("Code expired. Start again.")},{},{})
        }}}
        compose.onNodeWithText("One-time authorization code").performTextInput("test-code")
        compose.onNodeWithText("Complete sign-in").performScrollTo().performClick()
        compose.onNodeWithText("Code expired. Start again.").performScrollTo().assertExists()
        compose.onNodeWithText("Copy diagnostics").assertExists();shot("google-code-error")
    }
    @Test fun connectedGoogleAccountShowsEmailAndSignOut() {
        var signedOut=false
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {GoogleAccountSetup(
            AntigravityAuthState(AntigravityAuthStatus.SIGNED_IN,accountEmail="demo@example.com"),true,false,{},{},{},{signedOut=true})}}
        compose.onNodeWithText("demo@example.com").assertExists();shot("google-connected-dark")
        compose.onNodeWithText("Sign out").performClick();assertTrue(signedOut)
    }
    @Test fun keylessReadyScreenRendersInDarkTheme() {
        val model=MainViewModel(org.robolectric.RuntimeEnvironment.getApplication())
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {AgentSetupRoute("free-code",model.state.value,model)}}
        compose.onNodeWithText("Ready").assertExists();shot("keyless-ready-dark")
    }
    @Test fun hubAndSettingsExposeAgentSetupStates() {
        var opened=""
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {PhoneAgentsScreen(listOf(
            PhoneAgentRow("antigravity","Antigravity","Google account","Needs setup: Google sign-in"),
            PhoneAgentRow("free-code","Free-code","Free.ai","Ready")),{opened=it})}}
        compose.onNodeWithText("Needs setup: Google sign-in").assertExists();shot("agents-hub")
        compose.onNodeWithTag("agent:antigravity").performClick();assertEquals("antigravity",opened)
    }
    @Test fun settingsLinksDirectlyToEachAgentsSetup() {
        val model=MainViewModel(org.robolectric.RuntimeEnvironment.getApplication())
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {AppWideSettings(model.state.value,model)}}
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Agents & models"))
        compose.onNodeWithText("Agents & models").assertExists()
        shot("settings-agents-models")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Antigravity"))
        compose.onNodeWithText("Antigravity").performClick()
        assertEquals("antigravity",model.state.value.agentSetupId)
    }
    @Test fun firstRunUsesTheSameActionableSetupSurface() {
        val model=MainViewModel(org.robolectric.RuntimeEnvironment.getApplication())
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {AgentSetupRoute("antigravity",model.state.value.copy(startupStage=StartupStage.MODEL_SETUP),model)}}
        compose.onNodeWithText("Install and sign in with Google").performScrollTo().assertExists()
        shot("first-run-google-setup")
    }

    @Test fun publicCatalogSnapshotRendersProviderReportedNamesAndSpecifications() {
        val payload=javaClass.getResourceAsStream("/catalogs/openrouter-public-2026-12-03.json")!!.bufferedReader().readText()
        val models=ModelResponseParser.parse(payload)
        assertEquals(3,models.size)
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {SetupModelPicker(
            {ModelDiscoveryResult.Success(models,"OpenRouter public snapshot · 2026-12-03")},{},{})}}
        compose.onNodeWithText(models.first().displayName).assertExists()
        shot("model-picker",true)
    }

}
