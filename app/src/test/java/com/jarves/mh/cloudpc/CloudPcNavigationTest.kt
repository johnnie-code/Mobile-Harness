package com.jarves.mh.cloudpc

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcNavigationTest {
    @get:Rule val compose=createComposeRule()
    @Test fun playOpensDesktopAndExitPreservesMachineAndSession() {
        var open by mutableStateOf(false)
        val state=PcState(status=org.json.JSONObject().put("state","failed:OFFLINE"),terminal="retained scrollback",desktopConnection="Disconnected: OFFLINE")
        val sent=mutableListOf<org.json.JSONObject>()
        compose.setContent { MaterialTheme {
            if(open) DesktopSurface(state,{sent.add(it)},{open=false})
            else CloudPcPlay(state,{open=true})
        } }
        compose.onNodeWithText("failed:OFFLINE").assertExists()
        compose.onNodeWithText("▶  Play · Open desktop").performClick()
        compose.onNodeWithTag("desktop-surface").assertExists()
        compose.onNodeWithText("Disconnected: OFFLINE").assertExists()
        compose.onNodeWithText("Exit desktop").performClick()
        compose.onNodeWithText("▶  Play · Open desktop").assertExists()
        org.junit.Assert.assertEquals("retained scrollback",state.terminal)
        org.junit.Assert.assertTrue(sent.isEmpty())
    }
    @Test fun hidingControlsRemovesToolbarAndCanRestoreWithoutSendingDesktopInput() {
        val sent=mutableListOf<org.json.JSONObject>()
        compose.setContent {MaterialTheme {DesktopSurface(PcState(),{sent.add(it)},{})}}
        compose.onNodeWithText("Hide controls").performClick()
        compose.onNodeWithText("Exit desktop").assertDoesNotExist()
        compose.onNodeWithText("Keyboard").assertDoesNotExist()
        compose.onNodeWithText("Controls").performClick()
        compose.onNodeWithText("Exit desktop").assertExists()
        compose.onNodeWithText("Keyboard").assertExists()
        org.junit.Assert.assertTrue(sent.isEmpty())
    }
    @Test fun sshUnavailableExplainsTunnelWithoutDeadConnectButton() {
        compose.setContent { MaterialTheme { SshPanel(org.json.JSONObject().put("features",org.json.JSONObject().put("ssh",false))) } }
        compose.onNodeWithText("SSH through your Cloud PC tunnel").assertExists()
        compose.onNodeWithText("Connect SSH").assertDoesNotExist()
    }

}
