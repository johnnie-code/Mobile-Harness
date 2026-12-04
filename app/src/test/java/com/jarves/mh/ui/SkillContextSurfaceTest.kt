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
class SkillContextSurfaceTest {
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
        val file=File("../docs/releases/1.0.25/skills-evidence/$name.png")
        file.parentFile!!.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    private val context get()=RuntimeEnvironment.getApplication()
    @Before fun reset() { File(context.filesDir,"agent-context").deleteRecursively();context.getSharedPreferences("agent-context",0).edit().clear().commit() }
    @Test fun agentChipSkillActionTogglesOnlyTheSelectedAgentsSkill() {
        val store=AgentContextStore(context);store.importSkill("Review","Inspect changed code")
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.DARK) {Surface {AgentSkillsAction("mimo",null)}}}
        compose.onNodeWithContentDescription("Skills for current agent").assertHeightIsAtLeast(48.dp).performClick()
        shot("skills-dark-toggle")
        compose.onNodeWithContentDescription("Use Review for this agent").assertIsOff().performClick()
        compose.runOnIdle {
            val skill=store.skills().single()
            assertTrue(store.enabled("mimo",skill));assertFalse(store.enabled("claude-code",skill))
            assertTrue(store.prompt("mimo",null).contains("Inspect changed code"))
        }
    }
    @Test fun countTracksChangesMadeFromAnotherEntryPoint() {
        val store=AgentContextStore(context);store.importSkill("Review","Inspect changed code")
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface {AgentSkillsAction("mimo",null)}}}
        compose.onNodeWithText("Skills · 0").assertExists()
        compose.runOnIdle {store.toggle("mimo",store.skills().single(),true)}
        compose.onNodeWithText("Skills · 1").assertExists()
    }
    @Test fun composerPluginActionHasAccessibleNameAndMinimumTarget() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface {ComposerContextTools("claude-code",null,null) {}}}}
        shot("skills-light-composer")
        compose.onNodeWithContentDescription("Add plugin context").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Plugin context").assertExists()
        compose.onNodeWithText("App tools").assertIsNotEnabled()
        compose.onNodeWithText("Not enabled · configure in Settings → Plugins",substring=true).assertExists()
    }
}
