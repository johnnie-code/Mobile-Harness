package com.jarves.mh.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.*
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KageScreensTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var renderedView: android.view.View
    private val project=Project(name="Weekend studio",description="A personal workspace",language="General",slug="weekend-studio")
    private val chat=ProjectChat(title="A place for new ideas")
    private fun render(destination:String="Chat",drawer:Boolean=false,empty:Boolean=true,repositories:Boolean=false) {
        val app=RuntimeEnvironment.getApplication()
        AppPreferences(app).saveProjectChats(project.id,listOf(chat))
        val model=MainViewModel(app)
        val messages=if(empty)emptyList() else listOf(ChatMessage(fromUser=true,text="Help me plan a small reading app."),ChatMessage(fromUser=false,text="Let's start with a focused first version.\n\n### Your reading space\n- Save a book and your progress\n- Keep notes next to each title\n- A calm, offline-first library\n\nWhat would you like to build first?"))
        val state=AppUiState(projects=listOf(project),activeProject=project,activeChatId=chat.id,projectChats=listOf(chat),messages=messages,phoneAgentName="Claude Code",githubAuthStatus=if(repositories)GitHubAuthStatus.CONNECTED else GitHubAuthStatus.DISCONNECTED,githubLogin=if(repositories)"sample-owner" else null,githubRepositories=if(repositories)listOf(com.jarves.mh.network.GitHubRepository("sample-owner/reading-app","https://github.com/sample-owner/reading-app.git",false,"dev","Reading app",""),com.jarves.mh.network.GitHubRepository("sample-owner/notes","https://github.com/sample-owner/notes.git",true,"main","Notes","")) else emptyList())
        compose.setContent { renderedView=androidx.compose.ui.platform.LocalView.current; KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize().testTag("screen")) {
            KageHome(state,model,rememberLazyListState(),initialDestination=destination,initialDrawerOpen=drawer,restoreLastChat=false) {
                WorkspaceDestination(state,model)
            }
        }}}
        compose.waitForIdle()
    }
    private fun shot(name:String) {
        lateinit var image: Bitmap
        compose.runOnIdle {
            val view=renderedView.rootView
            image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(image)
            val globalClass=Class.forName("android.view.WindowManagerGlobal")
            val global=globalClass.getDeclaredMethod("getInstance").invoke(null)
            val roots=globalClass.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
            roots.filterIsInstance<android.view.View>().filter {it.visibility==android.view.View.VISIBLE}.forEach {root ->
                val location=IntArray(2);root.getLocationOnScreen(location)
                canvas.save();canvas.translate(location[0].toFloat(),location[1].toFloat());root.draw(canvas);canvas.restore()
            }
        }
        val file=File("../proof/kage-regression/$name.png").canonicalFile
        file.parentFile.mkdirs();file.outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun navigationKeepsHistoryProjectsAndCreateChoicesReachable() {
        render(drawer=true)
        listOf("Home","Inbox","Tasks","Drive","Plugins","Settings").forEach {compose.onNode(hasText(it,substring=false) and hasClickAction()).assertIsDisplayed()}
        compose.onNodeWithText("Inbox",substring=false).performClick()
        compose.onNodeWithText(chat.title,substring=false).assertIsDisplayed()
        compose.onNodeWithText(chat.title,substring=false).performTouchInput {longClick()}
        compose.onNodeWithText("Rename",substring=false).assertExists()
        compose.onNodeWithText("Rename",substring=false).performClick()
        compose.onNodeWithText("Save",substring=false).performClick()
        compose.onNodeWithContentDescription("Inbox actions").performClick()
        compose.onNodeWithText("New conversation or project").performClick()
        compose.onNodeWithText("New chat").assertIsDisplayed();compose.onNodeWithText("New project").assertIsDisplayed()
        shot("01-navigation-and-create")
    }
    @Test fun emptyChatHasSuggestionsAndAgentChipOpensPicker() {
        render();compose.onNodeWithText("What can I help you with?").assertIsDisplayed();shot("02-chat-empty")
        compose.onNodeWithContentDescription("Switch agent").performClick();compose.waitForIdle();shot("03-agent-picker");compose.onNodeWithText("Choose coding agent").assertIsDisplayed()
        compose.onAllNodesWithText("Unavailable",substring=true).assertCountEquals(0)
    }
    @Test fun agentsDestinationUsesOriginalHubAndNoUnsupportedRows() {
        render(destination="Agents");compose.onNodeWithText("AI Agent",useUnmergedTree=true).assertIsDisplayed();shot("04-original-agents")
        compose.onAllNodesWithText("Unavailable",substring=true).assertCountEquals(0)
        compose.onAllNodesWithText("Mirror",substring=true).assertCountEquals(0)
    }
    @Test fun chatShowsRealMarkdownAndMessageActions() {render(empty=false);compose.onNodeWithText("Your reading space").assertExists();shot("05-chat")}
    @Test fun composerShortcutsProduceAnEditableDraftAndMediaControlsRemainAvailable() {
        render()
        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(com.jarves.mh.R.string.chat_attach_files)).performClick()
        compose.onNodeWithText("Tools, commands & voice").performClick()
        compose.onNodeWithContentDescription("Prompt shortcuts").performClick()
        compose.onNodeWithText("/review").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("Review the actual project diff",substring=true)
        compose.onNodeWithContentDescription("Hold to talk").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(com.jarves.mh.R.string.chat_attach_files)).performClick()
        compose.onNodeWithText("Choose photos").assertExists()
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(com.jarves.mh.R.string.chat_take_photo)).assertExists()
        shot("21-composer-shortcuts-media")
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun voiceInfoIsHonestAndReadableInLargeFontLightLandscape() {
        val texts=mutableListOf<String>()
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.LIGHT) {
            val density=androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density,1.3f)) {Surface(Modifier.fillMaxSize()) {Column {HoldToTalk(texts::add)}}}
        }}
        compose.onNodeWithContentDescription("Speech input settings").performClick()
        compose.onNodeWithText("Speech input",substring=false).assertExists()
        compose.onNodeWithText("Close",substring=false).performScrollTo().assertHeightIsAtLeast(48.dp)
        assertTrue(texts.isEmpty());shot("22-voice-light-landscape")
    }
    @Test fun instructionsEditorShowsDiffAndSavesVersion() {
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize()) {OwnerInstructionsScreen()}}}
        compose.onNodeWithText("Owner instructions").assertExists()
        compose.onAllNodesWithText("USER.md",useUnmergedTree=true).onFirst().assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Call me Morgan. Keep explanations concise.")
        compose.onNodeWithText("Review changes").performScrollTo().performClick()
        compose.onNodeWithText("Save version").assertExists();shot("07-owner-instructions-diff")
        compose.onNodeWithText("Save version").performClick()
        assertEquals("Call me Morgan. Keep explanations concise.",com.jarves.mh.instructions.AgentContextStore(RuntimeEnvironment.getApplication()).read("USER.md"))
        shot("08-owner-instructions")
    }
    @Test fun instructionSaveFailurePreservesDraftAndOffersRecovery() {
        val reserved=com.jarves.mh.instructions.ManagedInstructions.END
        val store=com.jarves.mh.instructions.AgentContextStore(RuntimeEnvironment.getApplication());store.save("USER.md","Saved owner rule")
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface(Modifier.fillMaxSize()) {OwnerInstructionsScreen()}}}
        compose.onNode(hasSetTextAction()).performTextReplacement("Draft with $reserved")
        compose.onNodeWithText("Review changes").performScrollTo().performClick()
        compose.onNodeWithText("Save version").performScrollTo().performClick()
        compose.onNodeWithText("Instructions need attention").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retry loading").assertHeightIsAtLeast(48.dp)
        compose.onNode(hasSetTextAction()).assertTextContains("Draft with $reserved")
        assertEquals("Saved owner rule",store.read("USER.md"));shot("19-instructions-save-recovery")
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun instructionEditorWrapsAtLargeFontInLightLandscape() {
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.LIGHT) {
            val density=androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density,1.3f)) {Surface(Modifier.fillMaxSize()) {OwnerInstructionsScreen()}}
        }}
        compose.onNodeWithText("Version history").performScrollTo().performClick()
        compose.onNodeWithText("No saved versions").performScrollTo().assertExists();shot("20-instructions-light-landscape")
    }
    @Test fun skillsAreToggledPerAgentOnTheProductionScreen() {
        val store=com.jarves.mh.instructions.AgentContextStore(RuntimeEnvironment.getApplication())
        store.importSkill("Android checks","Run the relevant Android unit tests. Report what was tested.")
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize()) {SkillsScreen(project.id,"claude-code",listOf("claude-code" to "Claude Code","codex" to "Codex"))}}}
        compose.onNodeWithText("Android checks").assertExists()
        compose.onNodeWithText("Read instructions").performClick()
        compose.onNodeWithText("Run the relevant Android unit tests. Report what was tested.").assertExists()
        shot("09-skills")
    }
    @Test fun cloudDesktopControlsOverlayCanBeHidden() {
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {com.jarves.mh.cloudpc.DesktopSurface(com.jarves.mh.cloudpc.PcState(desktopConnection="Disconnected · preview fixture"),{},{})}}
        compose.onNodeWithTag("desktop-surface").assertExists();shot("10-cloud-desktop")
        compose.onNodeWithText("Hide controls").performClick();compose.onNodeWithText("Keyboard").assertDoesNotExist();shot("11-cloud-desktop-hidden-controls")
    }
    @Test fun githubMenuFiltersConnectedAccountRepositories() {
        render(repositories=true)
        compose.onNodeWithContentDescription("Chat and project actions").performClick()
        compose.onNodeWithText("GitHub repositories",substring=false).performClick()
        compose.onNodeWithText("sample-owner/reading-app").assertExists()
        compose.onNodeWithText("sample-owner/notes").assertExists();shot("12-github-repositories")
        compose.onNodeWithText("Find repository").performTextReplacement("reading")
        compose.onNodeWithText("sample-owner/notes").assertDoesNotExist()
        compose.onNodeWithText("sample-owner/reading-app").assertExists()
    }
    @Test fun settingsUsesGroupedSectionsAndVersion() {render(destination="Settings");compose.onNodeWithText("Router settings").assertIsDisplayed();shot("06-settings")
        compose.onNodeWithTag("phone-settings-list").performScrollToNode(hasText("About & updates",substring=false));compose.onNodeWithText("About & updates",substring=false).assertIsDisplayed();shot("13-settings-agent-workspace")
        compose.onNodeWithText("About & updates",substring=false).performClick()
        compose.onNodeWithText("kage · " + com.jarves.mh.BuildConfig.VERSION_NAME).assertExists();shot("14-restored-settings")
        compose.onNodeWithText("Back to Settings",substring=false).performClick()
        compose.onNodeWithTag("phone-settings-list").performScrollToNode(hasText("Router settings",substring=false));compose.onNodeWithText("Router settings",substring=false).performClick()
        compose.onNodeWithText("Your workspace, your way").assertExists()
    }
    @Test fun pluginsShowRealSchemasAndPerAgentGrants() {
        val context=RuntimeEnvironment.getApplication()
        File(context.filesDir,"mcp-plugins.json").delete()
        val store=com.jarves.mh.plugins.McpPluginStore(context)
        store.add(com.jarves.mh.plugins.McpImport("Documentation","https://example.com/mcp",emptyMap()),org.json.JSONArray("""[{"name":"search_docs","description":"Search connected documentation","inputSchema":{"type":"object","properties":{"query":{"type":"string"}}}}]"""))
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize()) {PluginsScreen("claude",listOf("claude" to "Claude Code","codex" to "Codex"),{})}}}
        compose.onNodeWithText("Add MCP server by URL / JSON").assertExists();shot("15-plugins")
        compose.onNodeWithText("Documentation").performClick()
        compose.onNodeWithText("search_docs").assertExists();compose.onNodeWithText("Show input schema").performClick()
        shot("16-plugin-permissions")
        compose.onNodeWithText("Back to Plugins").performClick()
        compose.onNodeWithText("Add MCP server by URL / JSON").performClick()
        compose.onNodeWithText("Connect and import tools").assertExists();shot("17-add-mcp")
        store.list().forEach {store.remove(it.id)}
    }

    @Test fun runControlsExplainLocalPauseAndKeepStopAvailable() {
        var paused by mutableStateOf(false);var stops=0
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize()) {Column {RunControlBar(paused,false,null,{paused=it},{stops++},{})}}}}
        compose.onNodeWithText("Pause worker").performClick()
        compose.onNodeWithText("Pauses this run’s phone process group.",substring=true).assertExists()
        shot("23-run-pause")
        compose.onNode(hasText("Pause local worker") and hasClickAction()).performClick()
        compose.onNodeWithText("Local worker paused").assertExists()
        compose.onNodeWithText("Continue worker").performClick();assertFalse(paused)
        compose.onNodeWithText("Stop",substring=false).performClick();assertEquals(1,stops)
    }

    @Test fun inlinePermissionCardShowsExplicitRunScopeAndRealDecisions() {
        var choice=""
        val request=ToolRequest(sessionId="session",toolName="Bash",explanation="Inspect the project changes",commandPreview="git status --short",risk=RiskLevel.HIGH,sessionGrantKey="scope")
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize()) {CompositionLocalProvider(LocalKageNavigation provides KageNavigation(approveSession={choice="session"})) {Column {ApprovalCard(request) {clicked,allowed->assertEquals(request,clicked);choice=if(allowed) "once" else "deny"}}}}}}
        compose.onNodeWithText("Changed arguments ask again",substring=true).assertExists()
        compose.onNodeWithText("Allow once").performClick();assertEquals("once",choice)
        compose.onNodeWithText("Allow for this run").performClick();assertEquals("session",choice)
        compose.onNodeWithText("Deny").performClick();assertEquals("deny",choice)
        shot("24-runtime-permission")
    }

    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun permissionRecoveryWrapsInLightLargeFontLandscape() {
        val request=ToolRequest(sessionId="run",toolName="edit",explanation="MiMo Code requests permission for src/Main.kt",risk=RiskLevel.HIGH,sessionGrantKey="scope",sessionGrantExplanation="Repeated MiMo permission patterns may cover different tool arguments. This grant ends with the run.")
        compose.setContent {renderedView=androidx.compose.ui.platform.LocalView.current;KageTheme(AppThemeMode.LIGHT) {
            val density=androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density,1.3f),LocalKageNavigation provides KageNavigation(approvalError="Your decision could not be sent. Retry or Stop the run.")) {
                Surface(Modifier.fillMaxSize()) {Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {ApprovalCard(request) {_,_->}}}
            }
        }}
        compose.onNodeWithText("Your decision could not be sent. Retry or Stop the run.").assertExists()
        compose.onNodeWithText("Allow for this run").performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Deny").assertHeightIsAtLeast(48.dp)
        shot("25-permission-light-landscape")
    }

}
