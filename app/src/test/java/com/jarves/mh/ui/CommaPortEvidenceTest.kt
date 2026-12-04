package com.jarves.mh.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import com.jarves.mh.data.AppPreferences
import com.jarves.mh.model.*
import com.jarves.mh.ui.theme.AppThemeMode
import com.jarves.mh.update.AppUpdateInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommaPortEvidenceTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var renderedView: android.view.View
    private fun render(destination: String, dark: Boolean = false, large: Boolean = false, update: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        val project = Project(name="Comma repo", description="UI reference fixture", language="Kotlin", slug="comma-fixture")
        val chat = ProjectChat(title="Start on refraction UI library")
        AppPreferences(app).saveProjectChats(project.id,listOf(chat))
        val model = MainViewModel(app)
        val state = AppUiState(projects=listOf(project),activeProject=project,projectChats=listOf(chat),activeChatId=chat.id,
            messages=listOf(
                ChatMessage(fromUser=true,text="Using the attached screenshot as a reference, please do a full pass on the Settings UI and fix the alignment inconsistencies.",attachments=listOf(ChatAttachment(displayName="Openai.pdf",relativePath="fixture.pdf",mimeType="application/pdf",sizeBytes=1000))),
                ChatMessage(fromUser=false,text="I'm doing another round of read-only inspection, first checking the current high-risk rebound points. Not deleting anything yet.")),
            changes=listOf(ChangeItem("src/Main.kt",12,3)),
            appUpdate=if(update) AppUpdateInfo(35,"1.0.34","https://github.com/johnnie-code/Mobile-Harness/releases/download/v1.0.34/mobile-harness-online.apk","a".repeat(64),120_000_000,"") else null,
            appUpdateVisible=update,appUpdateStatus=if(update) AppUpdateStatus.DOWNLOADING else null,appUpdateDownloadedBytes=30_000_000,appUpdateTotalBytes=120_000_000)
        compose.setContent {
            renderedView=LocalView.current
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,if(large)2f else 1f)) {
                KageTheme(if(dark)AppThemeMode.DARK else AppThemeMode.LIGHT) {
                    Surface(Modifier.fillMaxSize()) {
                        KageHome(state,model,rememberLazyListState(),initialDestination=destination,restoreLastChat=false) { WorkspaceDestination(state,model) }
                        CommaUpdateHost(state,model)
                    }
                }
            }
        }
        compose.waitForIdle()
    }
    private fun shot(name:String) {
        compose.runOnIdle {
            val root=renderedView.rootView
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(bitmap)
            val clazz=Class.forName("android.view.WindowManagerGlobal")
            val global=clazz.getDeclaredMethod("getInstance").invoke(null)
            val roots=clazz.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
            roots.filterIsInstance<android.view.View>().filter {it.visibility==android.view.View.VISIBLE}.forEach { view ->
                val location=IntArray(2);view.getLocationOnScreen(location)
                canvas.save();canvas.translate(location[0].toFloat(),location[1].toFloat());view.draw(canvas);canvas.restore()
            }
            val file=File("../proof/comma-port/$name.png").canonicalFile
            file.parentFile.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
            bitmap.recycle()
        }
    }
    @Test fun homeLight() {render("Overview");compose.onNodeWithText("Needs review",substring=false).assertExists();shot("home-light")}
    @Test fun homeDark() {render("Overview",dark=true);shot("home-dark")}
    @Test fun chatLight() {render("Chat");compose.onNodeWithContentDescription("Chat and project actions").assertExists();shot("chat-light")}
    @Test fun chatDark() {render("Chat",dark=true);shot("chat-dark")}
    @Test fun homeAt200PercentKeepsSendAndNavigationReachable() {render("Overview",large=true);compose.onNodeWithContentDescription("Send new task").assertIsDisplayed();compose.onNodeWithContentDescription("Open navigation").assertIsDisplayed();shot("home-large")}
    @Test fun chatAt200PercentKeepsComposerAndContextReachable() {render("Chat",large=true);compose.onNodeWithContentDescription("Context usage").assertIsDisplayed();shot("chat-large")}
    @Test fun updateProgressUsesByteCountsAndOffersCancel() {render("Overview",update=true);compose.onNodeWithText("25% · 30.0 MB of 120.0 MB").assertIsDisplayed();compose.onNodeWithText("Cancel",substring=false).assertIsDisplayed();shot("update-progress")}
    @Test fun navigationAt200PercentScrollsToSettings() {render("Overview",large=true);compose.onNodeWithContentDescription("Open navigation").performClick();compose.onNodeWithText("Settings",substring=false).performScrollTo().assertIsDisplayed();shot("navigation-large")}
}
