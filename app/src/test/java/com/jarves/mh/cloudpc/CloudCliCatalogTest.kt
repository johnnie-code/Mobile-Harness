package com.jarves.mh.cloudpc

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudCliCatalogTest {
    @get:Rule val compose=createComposeRule()
    private fun fixture(id: String="new-agent")=JSONObject("""{"id":"$id","name":"New CLI","vendor":"Test","homepage":"https://example.org","install":"true","binary":"bin/test","launch":[],"login":"none","login_args":[],"tty":true,"desktop":false,"state":"available","reason":"No account required","verified_at":"test","sources":["https://example.org"]}""")
    @Test fun packagedCatalogHasDistinctAgentsAndHonestUnknowns() {
        val entries=CloudCliCatalog.load(RuntimeEnvironment.getApplication())
        assertEquals(15,entries.size);assertEquals(entries.size,entries.distinctBy {it.id}.size)
        assertTrue(entries.none {it.id in setOf("antigravity","claude","deepseek")})
        assertEquals("unverified",entries.first {it.id=="mirror"}.state)
        assertEquals("wallet_sign_in",entries.first {it.id=="githook"}.data.getString("login"))
        entries.filter {it.state=="available"}.forEach {assertNotNull(it.install);assertNotNull(it.binary);assertTrue(it.data.getJSONArray("sources").length()>0)}
    }
    @Test fun anAdditionalEntryNeedsOnlyDataAndMissingInstallIsUnavailable() {
        val data=JSONObject().put("version",1).put("agents",org.json.JSONArray().put(fixture()).put(fixture("another")))
        val entries=CloudCliCatalog.parse(data.toString());assertEquals(2,entries.size)
        assertFalse(entries.first().desktop)
        assertEquals("unavailable",CloudCliEntry(fixture().put("install",JSONObject.NULL)).state)
    }
    @Test fun catalogRendersNoCredentialsAndUnknownReasonWithoutLaunch() {
        val missing=CloudCliEntry(fixture().put("install",JSONObject.NULL))
        compose.setContent {MaterialTheme {CloudCliEntryCard(missing) {error("Must not launch")}}}
        compose.onNodeWithText("New CLI").assertExists()
        compose.onNodeWithText("No verified install command/binary is available").assertExists()
        compose.onNodeWithText("Open New CLI on Cloud PC").assertIsNotEnabled()
    }
    @Test fun freebuffEntryShowsNotConnectedBeforeCredentialsOrMachine() {
        val freebuff=CloudCliCatalog.load(RuntimeEnvironment.getApplication()).first {it.id=="freebuff"}
        compose.setContent {MaterialTheme {CloudCliEntryCard(freebuff) {}}}
        compose.onNodeWithText("Freebuff").assertExists()
        compose.onNodeWithText("Not connected: installation and account must be checked on your Cloud PC").assertExists()
    }
}
