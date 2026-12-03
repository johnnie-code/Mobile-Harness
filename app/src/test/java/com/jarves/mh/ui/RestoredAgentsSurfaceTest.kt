package com.jarves.mh.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.R
import com.jarves.mh.model.*
import com.jarves.mh.network.*
import com.jarves.mh.runtime.*
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Native Compose JVM renders with explicit fixtures; never described as phone captures. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestoredAgentsSurfaceTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var view: android.view.View
    private var theme by mutableStateOf(AppThemeMode.LIGHT)
    private val app get() = RuntimeEnvironment.getApplication()
    private fun label(id: Int) = app.getString(id)
    private fun render(content: @Composable () -> Unit) {
        compose.setContent { view=LocalView.current; KageTheme(theme) { Surface(Modifier.fillMaxSize()) {content()} } }
        compose.waitForIdle()
    }
    private fun shot(name: String, synchronize: Boolean = true) {
        if (synchronize) compose.waitForIdle()
        val capture: () -> Unit = {
            val root=view.rootView
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(bitmap)
            val cls=Class.forName("android.view.WindowManagerGlobal")
            val global=cls.getDeclaredMethod("getInstance").invoke(null)
            val roots=cls.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
            roots.filterIsInstance<android.view.View>().filter {it.visibility==android.view.View.VISIBLE}.forEach { v ->
                val location=IntArray(2);v.getLocationOnScreen(location)
                canvas.save();canvas.translate(location[0].toFloat(),location[1].toFloat());v.draw(canvas);canvas.restore()
            }
            val file=File("../proof/restored-agents/$name-${theme.name.lowercase()}.png").canonicalFile
            file.parentFile.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
            if (synchronize) compose.runOnIdle(capture)
        else androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync(capture)
    }
    private fun both(name: String) {
        compose.runOnIdle {theme=AppThemeMode.LIGHT};compose.mainClock.advanceTimeByFrame();shot(name)
        compose.runOnIdle {theme=AppThemeMode.DARK};compose.mainClock.advanceTimeByFrame();shot(name)
    }
    private val installed = originalAgentKinds.associateWith {"fixture-installed"}
    @Composable private fun Hub(state: AppUiState, select: (AgentKind)->Unit = {}, save: (ProviderProfile,String)->Unit={_,_->}, login: ()->Unit={}, submit: (String)->Unit={}) {
        AgentScreen(state=state,onSaveProvider=save,
            onDiscoverModels={_,_->ModelDiscoveryResult.Success(listOf(DiscoveredModel("fixture-model")),"fixture://catalog")},
            onValidateProvider={_,_,_->ConnectionValidation.Success("Fixture connection verified")},onPing={},
            getSavedApiKey={""},getSavedApiKeys={emptyList()},onAddApiKey={_,_,_->emptyList()},onActivateApiKey={_,_->emptyList()},onRemoveApiKey={_,_->emptyList()},
            onSelectAgent=select,onStartAntigravityLogin=login,onSubmitAntigravityCode=submit)
    }
    @Test fun originalThreeCardsAndInstallationGuidance() {
        assertEquals(listOf("claude-code","deepseek-harness","antigravity"),originalAgentKinds.map {it.stableId})
        var fixture by mutableStateOf(AppUiState())
        render {Hub(fixture, select={fixture=fixture.copy(agentKind=it)})}
        both("01-hub-claude-card")
        compose.onNodeWithText("DeepSeek",useUnmergedTree=true).performClick();both("02-deepseek-card")
        compose.onNodeWithText("Antigravity",useUnmergedTree=true).performClick();both("03-antigravity-card")
        compose.onAllNodesWithText("MiMo",substring=true).assertCountEquals(0)
        compose.onAllNodesWithText("PocketForge",substring=true).assertCountEquals(0)
    }
    @Test fun claudeApiSetupAndOriginalProviderList() {
        render {Hub(AppUiState(installedAgentVersions=installed,provider=ProviderProfile(ProviderKind.ANTHROPIC)))}
        both("04-claude-api-setup")
        compose.onNodeWithText(label(R.string.provider_title_anthropic),useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.provider_title_opencode_go),useUnmergedTree=true).assertExists()
        both("05-original-providers-with-go")
    }
    @Test fun originalProviderModelSelection() {
        render {Hub(AppUiState(installedAgentVersions=installed,provider=ProviderProfile(ProviderKind.ANTHROPIC)))}
        compose.onNodeWithText(label(R.string.agent_ai_model),useUnmergedTree=true).performScrollTo().performClick()
        both("19-original-provider-model-selection")
    }
    @Test fun deepSeekGoSetup() {
        render {Hub(AppUiState(agentKind=AgentKind.DEEPSEEK_HARNESS,installedAgentVersions=installed,provider=ProviderProfile(ProviderKind.OPENCODE_GO)))}
        compose.onNodeWithText(label(R.string.provider_title_opencode_go),useUnmergedTree=true).assertExists()
        both("06-deepseek-opencode-go-setup")
    }
    @Test fun customKeylessEndpointAndHeaders() {
        render {Hub(AppUiState(installedAgentVersions=installed,provider=ProviderProfile(ProviderKind.CUSTOM,"http://127.0.0.1:8080","fixture-local",customHeaders="X-Tenant: fixture")))}
        compose.onNodeWithText(label(R.string.agent_custom_api_settings),useUnmergedTree=true).performScrollTo().performClick()
        compose.onNodeWithText(label(R.string.provider_custom_headers),useUnmergedTree=true).assertExists()
        both("07-custom-keyless-headers")
    }
    @Test fun antigravityGoogleSignInInvokesOriginalCallback() {
        var clicked=false
        render {Hub(AppUiState(agentKind=AgentKind.ANTIGRAVITY,installedAgentVersions=installed),login={clicked=true})}
        compose.onNodeWithText(label(R.string.agent_google_signin)).performScrollTo().performClick();assertTrue(clicked)
        both("08-antigravity-google-signin")
    }
    @Test fun antigravityCodeStepSubmitsEnteredCode() {
        var submitted=""
        render {Hub(AppUiState(agentKind=AgentKind.ANTIGRAVITY,installedAgentVersions=installed,
            antigravityAuth=AntigravityAuthState(status=AntigravityAuthStatus.AWAITING_CODE,authorizationUrl="https://accounts.google.com/o/oauth2/auth?fixture=1")),submit={submitted=it})}
        compose.onNodeWithText(label(R.string.st_one_time_auth_code)).performScrollTo().performTextInput("fixture-one-time-code")
        both("09-antigravity-code-step")
        compose.onNodeWithText(label(R.string.st_complete_signin)).performScrollTo().performClick();assertEquals("fixture-one-time-code",submitted)
    }
    @Test fun antigravityOriginalModelSheet() {
        render {Hub(AppUiState(agentKind=AgentKind.ANTIGRAVITY,installedAgentVersions=installed,
            antigravityAuth=AntigravityAuthState(status=AntigravityAuthStatus.SIGNED_IN,accountEmail="fixture@example.invalid"),
            antigravityModels=listOf("gemini-3.8-flash-high","claude-sonnet-4-6"),antigravityModel="gemini-3.8-flash-high"))}
        both("10-antigravity-connected")
        compose.onNodeWithText("Gemini 3.8 Flash (High)",useUnmergedTree=true).performScrollTo().performClick()
        both("11-antigravity-model-selection")
    }
    @Test fun originalMcpSetupAndEditor() {
        render {McpServersScreen {}}
        compose.waitUntil(5_000) { compose.onAllNodesWithText(label(R.string.mcp_empty_list)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(label(R.string.mcp_title)).assertExists();both("12-mcp-setup")
        compose.onNodeWithText(label(R.string.mcp_add_server)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isPopup()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(label(R.string.mcp_add_server)) and hasAnyAncestor(isPopup())).performClick()
        compose.mainClock.advanceTimeBy(500)
        // This upstream AlertDialog continually requests layout in Robolectric. Read its
        // real semantics and draw its windows without Compose's global idle heuristic.
        for (mode in listOf(AppThemeMode.LIGHT, AppThemeMode.DARK)) {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync { theme=mode }
            compose.mainClock.advanceTimeBy(500)
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val cls=Class.forName("android.view.WindowManagerGlobal")
                val global=cls.getDeclaredMethod("getInstance").invoke(null)
                val roots=cls.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
                val texts=mutableListOf<String>()
                fun semantics(node: androidx.compose.ui.semantics.SemanticsNode) {
                    node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.forEach {texts+=it.text}
                    node.children.forEach(::semantics)
                }
                fun visit(v: android.view.View) {
                    v.javaClass.methods.firstOrNull {it.name=="getSemanticsOwner" && it.parameterCount==0}
                        ?.invoke(v)?.let { semantics((it as androidx.compose.ui.semantics.SemanticsOwner).unmergedRootSemanticsNode) }
                    if (v is android.view.ViewGroup) for(i in 0 until v.childCount) visit(v.getChildAt(i))
                }
                roots.filterIsInstance<android.view.View>().forEach(::visit)
                assertTrue("Original MCP editor field must be present: $texts",label(R.string.mcp_server_name) in texts)
            }
            shot("13-mcp-add-server", synchronize=false)
        }
    }
    @Test fun originalLanguageFirstRun() {
        render {InitialLanguageSetupScreen("en",theme,{}, {}, {})}
        both("14-first-run-language")
    }
    @Test fun originalRuntimeFirstRun() {
        render {RuntimeSetupPromptScreen(selectedStacks=setOf(DevStack.WEB),selectedAgent=AgentKind.CLAUDE_CODE,
            themeMode=theme,currentLanguageCode="en",onSetLanguage={},onToggleTheme={},onToggleStack={},onSelectAgent={},onDownload={})}
        both("15-first-run-runtime")
    }
    @Test fun originalProviderOnboarding() {
        render {ProviderSetupScreen(initial=ProviderProfile(ProviderKind.ANTHROPIC),onboarding=true,agentKind=AgentKind.CLAUDE_CODE,initialStep=1,
            currentLanguageCode="en",onSetLanguage={},onSave={_,_->},onSkip={},onDiscover={_,_->ModelDiscoveryResult.Success(emptyList(),"fixture")},
            onValidate={_,_,_->ConnectionValidation.Success("fixture")},onSelectAgent={},onToggleTheme={},themeMode=theme)}
        compose.onNodeWithText(label(R.string.provider_connect_ai)).assertExists()
        both("16-provider-onboarding")
    }
    @Test fun originalAntigravityOnboardingCode() {
        render {AntigravityOnboardingScreen(state=AppUiState(agentKind=AgentKind.ANTIGRAVITY,antigravityAuth=AntigravityAuthState(status=AntigravityAuthStatus.AWAITING_CODE)),
            currentLanguageCode="en",onSetLanguage={},onStartLogin={},onSubmitCode={},onContinue={},onSkip={},onSelectAgent={},onToggleTheme={})}
        both("17-antigravity-onboarding-code")
    }
    @Test fun originalChatChooserExposesOnlyThreeAgents() {
        var selected: AgentKind? = null
        render {AgentSwitchSheet(AgentKind.CLAUDE_CODE,{selected=it},{})}
        both("21-original-chat-agent-chooser")
        compose.onNodeWithText(label(R.string.agent_title_deepseek)).performClick()
        assertEquals(AgentKind.DEEPSEEK_HARNESS,selected)
        compose.onAllNodesWithText("MiMo",substring=true).assertCountEquals(0)
    }
    @Test fun settingsKeepsOriginalHubEntryAndSeparatePlugins() {
        val model=MainViewModel(app)
        render {AppWideSettings(AppUiState(),model)}
        compose.onNodeWithText("Open Agents").performScrollTo().assertExists();both("18-settings-agent-entry")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Plugins"))
        compose.onNodeWithText("Plugins").assertExists();both("20-settings-independent-plugins")
    }
}
