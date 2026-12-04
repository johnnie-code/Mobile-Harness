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
class StructureEvidenceTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var renderedView: android.view.View
    private val project=Project(name="Weekend studio",description="A personal workspace",language="General",slug="weekend-studio")
    private val chat=ProjectChat(title="A place for new ideas")
    private fun render(destination:String="Chat",drawer:Boolean=false,empty:Boolean=true,repositories:Boolean=false) {
        val app=RuntimeEnvironment.getApplication()
        AppPreferences(app).saveProjectChats(project.id,listOf(chat))
        val model=MainViewModel(app)
        val messages=if(empty)emptyList() else listOf(ChatMessage(fromUser=true,text="Help me plan a small reading app."),ChatMessage(fromUser=false,text="Let's start with a focused first version.\n\n### Your reading space\n- Save a book and your progress\n- Keep notes next to each title\n- A calm, offline-first library\n\nWhat would you like to build first?"))
        val state=AppUiState(projects=listOf(project),activeProject=project,activeChatId=if(destination=="Projects") null else chat.id,projectChats=listOf(chat),messages=messages,phoneAgentName="Claude Code",androidProjectDetected=true,
            workspaceFiles=listOf(WorkspaceEntry("src","src",true,0,childCount=2),WorkspaceEntry("src/Main.kt","Main.kt",false,1,1400),WorkspaceEntry("README.md","README.md",false,0,820),WorkspaceEntry("build.gradle.kts","build.gradle.kts",false,0,2600)),
            changes=listOf(ChangeItem("src/Main.kt",12,3,listOf(DiffLine(DiffLineType.CONTEXT,"fun main() {"),DiffLine(DiffLineType.ADDITION,"    startReadingSpace()"),DiffLine(DiffLineType.CONTEXT,"}"))),ChangeItem("README.md",4,0)),
            projectTerminalLines=listOf(TerminalOutputLine(command="git status --short",output=" M src/Main.kt\n M README.md"),TerminalOutputLine(command="./gradlew test",output="BUILD SUCCESSFUL\n24 tests passed")),
githubAuthStatus=if(repositories)GitHubAuthStatus.CONNECTED else GitHubAuthStatus.DISCONNECTED,githubLogin=if(repositories)"sample-owner" else null,githubRepositories=if(repositories)listOf(com.jarves.mh.network.GitHubRepository("sample-owner/reading-app","https://github.com/sample-owner/reading-app.git",false,"dev","Reading app",""),com.jarves.mh.network.GitHubRepository("sample-owner/notes","https://github.com/sample-owner/notes.git",true,"main","Notes","")) else emptyList())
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
        val file=File("../proof/structure/$name.png").canonicalFile
        file.parentFile.mkdirs();file.outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun landing() { render(destination="Overview"); shot("landing") }
    @Test fun projects() { render(destination="Projects"); shot("projects") }
    @Test fun chat() { render(destination="Chat",empty=false); shot("chat") }
    @Test fun agents() { render(destination="Agents"); shot("agents") }
    @Test fun settings() { render(destination="Settings"); shot("settings") }
    @Test fun files() { render(); compose.onNodeWithContentDescription("Chat and project actions").performClick(); compose.onAllNodesWithText("Files",substring=false).onLast().performClick(); compose.waitForIdle(); shot("files") }
    @Test fun diffs() { render(); compose.onNodeWithContentDescription("Chat and project actions").performClick(); compose.onAllNodesWithText("Changes",substring=false).onLast().performClick(); compose.waitForIdle(); shot("diffs") }
    @Test fun terminal() { render(); compose.onNodeWithContentDescription("Chat and project actions").performClick(); compose.onAllNodesWithText("Terminal",substring=false).onLast().performClick(); compose.waitForIdle(); shot("terminal") }
    @Test fun builds() { render(); compose.onNodeWithContentDescription("Chat and project actions").performClick(); compose.onNodeWithText("Build",substring=false).performClick(); compose.waitForIdle(); shot("builds") }
    @Test fun navigationIndexKeepsSettingsAndActiveConversationReachable() {
        render(destination="Overview")
        compose.onNodeWithContentDescription("Open navigation").performClick()
        listOf("Home","Inbox","Tasks","Drive","Plugins","Settings").forEach {compose.onNode(hasText(it,substring=false) and hasClickAction()).assertExists()}
        compose.onNodeWithText("Settings",substring=false).performClick()
        compose.onNodeWithContentDescription("Resume conversation").performClick()
        compose.onNodeWithContentDescription("Chat and project actions").performClick()
        listOf("Files","Changes","Terminal","Build").forEach {compose.onNodeWithText(it,substring=false).assertExists()}
    }
    @Test fun projectCreationAndEveryImportAreGroupedInOneSheet() {
        render(destination="Projects")
        compose.onNodeWithText("Add",substring=false).performClick()
        compose.onNodeWithText("Add to your library").assertExists()
        listOf("Quick project","New project","Import ZIP","Clone Git URL","GitHub repositories").forEach {compose.onNodeWithText(it,substring=false).assertExists()}
    }
}
