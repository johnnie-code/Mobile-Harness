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
class ChatPlanSurfaceTest {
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
        val file=File("../docs/releases/1.0.25/chat-plan-evidence/$name.png")
        file.parentFile!!.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private val context get()=RuntimeEnvironment.getApplication()
    @Before fun reset() { com.jarves.mh.plans.ChatPlanStore(context).save("project","chat",com.jarves.mh.plans.ChatPlan()) }
    @Test fun editsRequireSaveBeforeExplicitApprovalAndSurviveReopen() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {Surface {ChatPlanAction("project","chat")}}}
        compose.onNodeWithText("Plan").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("New step").performTextInput("Inspect parser")
        compose.onNodeWithText("Add step").performScrollTo().performClick()
        compose.onNodeWithText("Approve saved plan").assertIsNotEnabled()
        compose.onNodeWithText("Save plan").performScrollTo().performClick()
        compose.onNodeWithText("Approve saved plan").performScrollTo().performClick()
        compose.runOnIdle {assertTrue(com.jarves.mh.plans.ChatPlanStore(context).load("project","chat").approved)}
        compose.onNodeWithText("Chat plan").performScrollTo()
        shot("26-plan-dark-approved")
        compose.onNodeWithContentDescription("Mark step 1 complete").performScrollTo().performClick()
        compose.onNodeWithText("Save plan").performScrollTo().performClick()
        compose.runOnIdle {assertFalse(com.jarves.mh.plans.ChatPlanStore(context).load("project","chat").approved)}
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun lightLargeFontEmptyPlanDisclosesNativeLimit() {
        compose.setContent {view=LocalView.current;androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2f,1.5f)) {KageTheme(AppThemeMode.LIGHT) {Surface {ChatPlanAction("project","chat")}}}}
        compose.onNodeWithText("Plan").performClick()
        compose.onNodeWithText("Chat plan").assertExists()
        compose.onNodeWithText("Saved steps are included",substring=true).assertExists()
        shot("27-plan-light-large-landscape")
        compose.onNodeWithText("Approve saved plan").performScrollTo().assertIsNotEnabled()
    }
}
