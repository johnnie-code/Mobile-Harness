package com.jarves.mh.ui

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.model.*
import com.jarves.mh.runtime.*
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ParallelBoardSurfaceTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: View
    private fun content(dark: Boolean=false, scale: Float=1f, body: @Composable ()->Unit) {
        compose.setContent {view=LocalView.current;KageTheme(if(dark)AppThemeMode.DARK else AppThemeMode.LIGHT) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,scale)) {
                Surface(Modifier.fillMaxSize()) {Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(KageSpace.md)) {body()}}
            }
        }}
    }
    private fun shot(name: String)=compose.runOnIdle {
        val root=view.rootView;val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap)
        val type=Class.forName("android.view.WindowManagerGlobal");val global=type.getDeclaredMethod("getInstance").invoke(null)
        val roots=type.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
        roots.filterIsInstance<View>().filter {it.visibility==View.VISIBLE}.forEach {item ->
            val position=IntArray(2);item.getLocationOnScreen(position);canvas.save();canvas.translate(position[0].toFloat(),position[1].toFloat());item.draw(canvas);canvas.restore()
        }
        File("../proof/parallel-regression/$name.png").apply {parentFile!!.mkdirs()}.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private fun task(status: ParallelTaskStatus)=ParallelTask("run-task-1","parallel/run/task-1","parallel-run-1","Review the parser",status=status,sessionId="session-one")
    @Test fun idleBoardStartsExactlyTheEnteredTasksAndDoesNotStartOnComposition() {
        var sent: List<String>?=null
        content {ParallelBoardContent(ParallelRunSnapshot(),ParallelReviewState(),"Harness",true,
            {sent=it},{},{_,_,_,_->},{_,_->},{},{},{},{})}
        assertNull(sent)
        compose.onNodeWithText("Open MiMo Code in Agents").assertDoesNotExist()
        compose.onNodeWithText("First-time parallel-task setup is unavailable in this version. Previously configured runs can still be used.").assertExists()
        compose.onNodeWithText("Task 1").performScrollTo().performTextInput("Review parser")
        compose.onNodeWithText("Task 2").performScrollTo().performTextInput("Write regression tests")
        shot("board-light-idle")
        compose.onNodeWithText("Start parallel tasks").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("Review parser","Write regression tests"),sent)
    }
    @Test fun permissionCardRequiresAnExplicitChoiceAndCarriesTaskSessionAndApprovalIds() {
        val decisions=mutableListOf<List<Any>>()
        val t=task(ParallelTaskStatus.WAITING).copy(detail="Waiting for your permission",permissions=listOf(ToolRequest("approval-one","session-one","Write","Edit parser.kt",risk=RiskLevel.HIGH)))
        content(true) {ParallelBoardContent(ParallelRunSnapshot("run",true,tasks=listOf(t)),ParallelReviewState(),"Harness",false,
            {},{},{task,session,approval,yes -> decisions.add(listOf(task,session,approval,yes))},{_,_->},{},{},{},{})}
        assertTrue(decisions.isEmpty())
        compose.onNodeWithText("Allow once").performScrollTo().assertHeightIsAtLeast(48.dp)
        shot("board-dark-permission")
        compose.onNodeWithText("Deny").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(listOf("run-task-1","session-one","approval-one",false)),decisions)
    }
    @Test fun committingTaskFilesRequiresTheExplicitConfirmation() {
        val calls=mutableListOf<ParallelReviewAction>()
        val t=task(ParallelTaskStatus.FAILED).copy(tree=WorktreeActions.TaskTree(File("/retained/run/task-1"),"mh/subagents/run/task-1",WorktreeActions.Source("head","dev")),error="Connection closed")
        content {ParallelBoardContent(ParallelRunSnapshot("run",false,tasks=listOf(t)),ParallelReviewState(),"Harness",true,
            {},{},{_,_,_,_->},{_,action -> calls.add(action)},{},{},{},{})}
        compose.onNodeWithText("Commit task files").performScrollTo().performClick()
        assertTrue(calls.isEmpty())
        compose.onNodeWithText("Commit all task files?").assertExists()
        shot("board-light-commit-confirmation")
        compose.onAllNodesWithText("Commit task files").onLast().performClick()
        assertEquals(listOf(ParallelReviewAction.COMMIT),calls)
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi")
    fun interruptedLandscapeUsesReadableStatusAndRetainsRecoveryControlsAtLargeFont() {
        val t=task(ParallelTaskStatus.INTERRUPTED).copy(detail="Interrupted · worktree retained",error="The app restarted before completion was confirmed.")
        content(true,1.3f) {ParallelBoardContent(ParallelRunSnapshot("run",false,tasks=listOf(t)),ParallelReviewState(),"Harness",true,
            {},{},{_,_,_,_->},{_,_->},{},{},{},{})}
        compose.onNodeWithText("● Interrupted").performScrollTo().assertExists()
        shot("board-dark-landscape-interrupted")
        compose.onNodeWithText("Source terminal").performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Send reports to parent chat").performScrollTo().assertHeightIsAtLeast(48.dp)
    }
}
