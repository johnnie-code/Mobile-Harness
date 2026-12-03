package com.jarves.mh.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.jarves.mh.runtime.PhoneAgents
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],qualifiers="w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MimoAgentSurfaceTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var view: android.view.View
    private fun render(theme: AppThemeMode, failed: Boolean=false, installing: Boolean=false, fontScale: Float=1f) {
        val model=MainViewModel(RuntimeEnvironment.getApplication())
        val descriptor=PhoneAgents.all.single {it.id=="mimo"}
        val state=AppUiState(guestAgentId="mimo",phoneAgentName=descriptor.name,
            phoneSetupFailed=failed,phoneInstalling=installing,phoneSetupStage=if(installing) "Installing" else "Checking",phoneModelPicker=true,phoneCanCancelSetup=true,
            phoneSetupMessage=if(failed) "MiMo Code could not be prepared. Check your connection or sign-in and retry." else if(installing) "Installing MiMo Code…" else "Ready on this phone",
            phoneModels=if(failed || installing) emptyList() else listOf("anthropic/model" to "Connected model"),phoneSelectedModel="anthropic/model")
        compose.setContent {
            view=LocalView.current
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
                KageTheme(theme) { Surface(Modifier.fillMaxSize()) {
                    PhoneAgentsScreen(listOf(PhoneAgentRow("mimo",descriptor.name,descriptor.description,
                        if(failed) "Needs attention" else if(installing) "Installing" else "Ready",selected=true)),{},
                        setup={AgentSessionAccess(state,model)})
                } }
            }
        }
    }
    private fun shot(name: String) {
        compose.waitForIdle()
        compose.runOnIdle {
            val root=view.rootView
            val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            val path=File("../docs/releases/1.0.25/phase1-evidence/$name.png").canonicalFile
            path.parentFile!!.mkdirs()
            path.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun connectedModelUsesExistingSelectedSummaryAndRowInDarkTheme() {
        render(AppThemeMode.DARK)
        compose.onNodeWithText("Ready on this phone").assertIsDisplayed()
        compose.onNodeWithText("Change API key").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Model: Connected model").assertIsDisplayed()
        compose.onNodeWithTag("agent:mimo").assertHeightIsAtLeast(48.dp)
        shot("mimo-dark-ready")
        compose.onNodeWithText("Model: Connected model").performClick()
        compose.onNodeWithText("Connected model").assertIsDisplayed()
    }
    @Test fun failureHasPersistentRecoveryAndDiagnosticsInLightTheme() {
        render(AppThemeMode.LIGHT,failed=true)
        compose.onNodeWithText("Try again").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("View install log").assertIsDisplayed().performClick()
        compose.onNodeWithText("Install log").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        shot("mimo-light-retry")
    }
    @Test @Config(qualifiers="w915dp-h412dp-land-xhdpi")
    fun installationAtLargeFontInLandscapeRemainsScrollableAndCancellable() {
        render(AppThemeMode.DARK,installing=true,fontScale=1.3f)
        compose.onNodeWithText("Cancel installation").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Installing MiMo Code…").assertIsDisplayed()
        compose.onAllNodes(hasText("%",substring=true)).assertCountEquals(0)
        shot("mimo-landscape-install-130")
    }
}
