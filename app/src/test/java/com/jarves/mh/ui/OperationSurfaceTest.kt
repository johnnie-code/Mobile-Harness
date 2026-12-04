package com.jarves.mh.ui

import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.jarves.mh.ui.theme.AppThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], qualifiers="w412dp-h915dp-xhdpi")
class OperationSurfaceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun extractionHasOperationNameAndNoInventedPercentage() {
        compose.setContent { KageTheme(AppThemeMode.LIGHT) { Surface {OperationProgress("Extracting runtime…")} } }
        compose.onNodeWithText("Extracting runtime…").assertIsDisplayed()
        compose.onAllNodes(hasText("%",substring=true)).assertCountEquals(0)
    }
    @Test fun downloadPercentIsExplicitlyScopedToDownloadInDarkTheme() {
        compose.setContent {KageTheme(AppThemeMode.DARK) {Surface {OperationProgress("Downloading runtime…",25,100,false)}}}
        compose.onNodeWithText("Download · 25% · 25 / 100 bytes").assertIsDisplayed()
    }
    @Test fun disabledSystemMotionUsesStaticWorkingState() {
        val resolver=RuntimeEnvironment.getApplication().contentResolver
        Settings.Global.putFloat(resolver,Settings.Global.ANIMATOR_DURATION_SCALE,0f)
        try {
            compose.setContent {KageTheme {Surface {OperationProgress("Checking installation…")}}}
            compose.onNodeWithText("Working…").assertIsDisplayed()
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)).assertCountEquals(0)
        } finally {Settings.Global.putFloat(resolver,Settings.Global.ANIMATOR_DURATION_SCALE,1f)}
    }
    @Test fun composerStatusIsReadableTextRatherThanOnlyAColorDot() {
        compose.setContent {KageTheme {Surface {KageComposerAgent("MiMo Code","mimo",false,{},"Account needed")}}}
        compose.onNodeWithText("Account needed").assertIsDisplayed()
    }
}
