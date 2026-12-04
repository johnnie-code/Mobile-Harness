package com.jarves.mh.ui

import androidx.compose.material3.Surface
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalView
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.jarves.mh.instructions.AgentContextStore
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DiffReviewSurfaceTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private fun shot(name: String) = compose.runOnIdle {
        val root=view.rootView
        val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap)
        val globalClass=Class.forName("android.view.WindowManagerGlobal")
        val global=globalClass.getDeclaredMethod("getInstance").invoke(null)
        val roots=globalClass.getDeclaredField("mViews").apply {isAccessible=true}.get(global) as List<*>
        roots.filterIsInstance<android.view.View>().filter {it.visibility==android.view.View.VISIBLE}.forEach { item ->
            val position=IntArray(2);item.getLocationOnScreen(position)
            canvas.save();canvas.translate(position[0].toFloat(),position[1].toFloat());item.draw(canvas);canvas.restore()
        }
        val file=File("../docs/releases/1.0.25/diff-review-evidence/$name.png")
        file.parentFile!!.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private val change=com.jarves.mh.model.ChangeItem("src/Parser.kt",1,1,listOf(
        com.jarves.mh.model.DiffLine(com.jarves.mh.model.DiffLineType.DELETION,"return value!!",12,null),
        com.jarves.mh.model.DiffLine(com.jarves.mh.model.DiffLineType.ADDITION,"return value ?: fallback",null,12)))
    @Test fun hunkCommentEntersDraftOnlyAfterExplicitAction() {
        var draft=""
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {Surface {FileDiffCard(change) {draft=it}}}}
        compose.onNodeWithText("Review file diff").assertHeightIsAtLeast(48.dp).performClick()
        shot("28-file-diff-dark")
        compose.onNodeWithText("Comment on hunk 1").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Hunk feedback").performTextInput("Add a null input test")
        compose.runOnIdle {assertEquals("",draft)}
        compose.onNodeWithText("Add feedback to draft").performScrollTo().performClick()
        compose.runOnIdle {assertTrue(draft.contains("Add a null input test"));assertTrue(draft.contains("return value ?: fallback"))}
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun lightLargeFontBinaryPreviewDoesNotOfferFakeTextComment() {
        compose.setContent {view=LocalView.current;CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2f,1.5f)) {KageTheme(AppThemeMode.LIGHT) {Surface {FileDiffCard(change.copy(binary=true,diffLines=emptyList())) {error("Must not comment on absent hunk")}}}}}
        compose.onNodeWithText("Review file diff").performClick()
        compose.onNodeWithText("Binary file · text preview unavailable").assertExists()
        compose.onNodeWithText("Comment on hunk 1").assertDoesNotExist()
        shot("29-file-diff-light-large-landscape")
    }
}
