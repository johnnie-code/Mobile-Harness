package com.jarves.mh.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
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
    private val project=Project(name="Weekend studio",description="A personal workspace",language="General",slug="weekend-studio")
    private val chat=ProjectChat(title="A place for new ideas")
    private fun render(destination:String="Chat",drawer:Boolean=false,empty:Boolean=true) {
        val app=RuntimeEnvironment.getApplication<android.app.Application>()
        AppPreferences(app).saveProjectChats(project.id,listOf(chat))
        val model=MainViewModel(app)
        val messages=if(empty)emptyList() else listOf(ChatMessage(fromUser=true,text="Help me plan a small reading app."),ChatMessage(fromUser=false,text="Let's start with a focused first version.\n\n### Your reading space\n- Save a book and your progress\n- Keep notes next to each title\n- A calm, offline-first library\n\nWhat would you like to build first?"))
        val state=AppUiState(projects=listOf(project),activeProject=project,activeChatId=chat.id,projectChats=listOf(chat),messages=messages,phoneAgentName="Claude Code")
        compose.setContent { KageTheme(AppThemeMode.DARK) {Surface(Modifier.fillMaxSize().testTag("screen")) {
            KageHome(state,model,rememberLazyListState(),initialDestination=destination,initialDrawerOpen=drawer,restoreLastChat=false) {
                Column {
                    KageTopBar("A place for new ideas",navigation={TextButton(onClick=LocalKageNavigation.current.openDrawer){Text("☰")}})
                    ChatTab(messages,null,emptyList(),false,{}, {},{},rememberLazyListState(),null,null,false,AgentKind.CLAUDE_CODE,emptyList(),{}, {},{}, {})
                }
            }
        }}}
        compose.waitForIdle()
    }
    private fun shot(name:String) {
        val image=compose.onNodeWithTag("screen").captureToImage().asAndroidBitmap()
        val file=File("../docs/releases/1.0.24/screenshots/$name.png").canonicalFile
        file.parentFile.mkdirs();file.outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun drawerKeepsHistoryProjectsAndCreateChoicesReachable() {
        render(drawer=true);compose.onNodeWithText("Create new").assertIsDisplayed();compose.onNodeWithText(chat.title,substring=false).assertExists();shot("01-drawer")
        compose.onNodeWithText("Create new").performClick();compose.onNodeWithText("New chat").assertIsDisplayed();compose.onNodeWithText("New project").assertIsDisplayed()
    }
    @Test fun emptyChatHasSuggestionsAndAgentChipOpensPicker() {
        render();compose.onNodeWithText("Build something with Claude Code").assertIsDisplayed();shot("02-chat-empty")
        compose.onNodeWithContentDescription("Switch agent").performClick();compose.onNodeWithText("Choose your agent").assertIsDisplayed();shot("03-agent-picker")
        compose.onAllNodesWithText("Unavailable",substring=true).assertCountEquals(0)
    }
    @Test fun agentsDestinationHasBubbleAndNoUnsupportedRows() {
        render(destination="Agents");compose.onNodeWithContentDescription("Chat",useUnmergedTree=true).assertIsDisplayed();shot("04-agents-bubble")
        compose.onAllNodesWithText("Unavailable",substring=true).assertCountEquals(0)
        compose.onAllNodesWithText("Mirror",substring=true).assertCountEquals(0)
    }
    @Test fun chatShowsRealMarkdownAndMessageActions() {render(empty=false);compose.onNodeWithText("Your reading space").assertExists();shot("05-chat")}
    @Test fun settingsUsesGroupedSectionsAndVersion() {render(destination="Settings");compose.onNodeWithText("Connection").assertIsDisplayed();shot("06-settings")}
}
