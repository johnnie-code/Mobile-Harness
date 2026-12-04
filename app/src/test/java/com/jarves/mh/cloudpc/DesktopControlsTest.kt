package com.jarves.mh.cloudpc

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.ui.KageTheme
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w720dp-h360dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesktopControlsTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private fun capture(name: String) = compose.runOnIdle {
        val root=view.rootView
        val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        val file=File("../docs/releases/1.0.25/cloudpc-evidence/$name.png")
        file.parentFile!!.mkdirs();file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun darkLandscapeLargeFontKeepsAllKeyboardAndClipboardActions() {
        val keys=mutableListOf<Int>();var copied=false
        compose.setContent { view=LocalView.current; KageTheme(AppThemeMode.DARK) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,1.3f)) {
                Surface { DesktopControls(PcState(desktopConnection="Disconnected · retrying"),{},{},{},{},
                    {keys.add(it.getInt("key"))},{},{copied=true}) }
            }
        }}
        compose.onNodeWithText("Exit desktop").assertHeightIsAtLeast(48.dp)
        capture("desktop-dark-landscape")
        compose.onNodeWithText("Enter").performScrollTo().performClick()
        compose.onNodeWithText("Copy remote").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {assertEquals(listOf(0xff0d,0xff0d),keys);assertTrue(copied)}
    }
    @Test fun lightPendingLaunchDisablesDuplicateRequestsAndExplainsOperation() {
        var requests=0
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface {
            CloudPcPlay(PcState(pendingDesktop=true,status=org.json.JSONObject().put("state","starting"))) {requests++}
        }}}
        compose.onNodeWithText("Waiting for machine to be ready…").assertIsNotEnabled()
        compose.onNodeWithText("Starting machine · the desktop will open when ready").assertExists()
        capture("desktop-light-starting")
        compose.runOnIdle {assertEquals(0,requests)}
    }
}
