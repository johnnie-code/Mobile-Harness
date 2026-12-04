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
import com.jarves.mh.phone.*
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
class PhoneControlSurfaceTest {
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
        File("../docs/releases/1.0.25/phone-control-evidence/$name.png").apply {parentFile!!.mkdirs()}.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun consentDoesNotApproveOnCompositionAndCarriesTheExactAction() {
        val decisions=mutableListOf<PhoneDecision>()
        val request=PhoneConsent("one",PhoneActor("mimo","runtime-one"),"phone.sms.send","{\"number\":\"+15551234567\",\"text\":\"Owner-approved message\"}")
        content(dark=true) {PhoneConsentContent(request) {decisions+=it}}
        assertTrue(decisions.isEmpty())
        compose.onNodeWithText("mimo · phone.sms.send").assertExists()
        compose.onNodeWithText("Allow once").assertHeightIsAtLeast(48.dp)
        shot("consent-dark")
        compose.onNodeWithText("Deny").performClick()
        assertEquals(listOf(PhoneDecision.DENY),decisions)
    }
    @Test @Config(qualifiers="w915dp-h412dp-xhdpi") fun legacyConnectionCannotClaimASessionGrantAndLargeFontWraps() {
        content(scale=1.3f) {PhoneConsentContent(PhoneConsent("two",PhoneActor("claude",null),"phone.screen.capture","{}")) {}}
        compose.onNodeWithText("This session").assertIsNotEnabled()
        compose.onNodeWithText("Always for this action").performScrollTo().assertHeightIsAtLeast(48.dp)
        shot("consent-light-landscape")
    }
    @Test fun settingsExplainAndroidPermissionFallbacksAndDoNotEnableControlAutomatically() {
        compose.setContent {view=LocalView.current;KageTheme(AppThemeMode.LIGHT) {Surface(Modifier.fillMaxSize()) {PhoneControlScreen {}}}}
        compose.onNodeWithText("Phone actions off").assertExists()
        compose.onNodeWithText("● Calls: Dialer fallback").assertExists()
        shot("settings-light-permissions")
        compose.onNodeWithText("Wi-Fi ADB").performScrollTo().assertExists()
        compose.onNodeWithText("Check / install ADB").performScrollTo().assertHeightIsAtLeast(48.dp)
        shot("settings-light-adb")
    }

}
