package com.jarves.mh.runtime

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class AntigravityAuthControllerTest {
    private val app get()=RuntimeEnvironment.getApplication()
    private val credential get()=File(app.filesDir,"runtime/ubuntu/root/.gemini/antigravity-cli/antigravity-oauth-token")
    @Before fun resetFixture() {credential.delete()}
    @Test fun staleSavedFlagCannotProduceSignedInWithoutOfficialCredential() {
        var saved: Boolean?=null
        val controller=AntigravityAuthController(app,true,"person@example.com") {value,_->saved=value}
        assertEquals(AntigravityAuthStatus.SIGNED_OUT,controller.state.value.status)
        assertEquals(false,saved)
    }
    @Test fun signOutDeletesOnlyTheOfficialCredentialAndUpdatesState() = runBlocking {
        credential.parentFile.mkdirs();credential.writeText("opaque-test-fixture")
        val sibling=File(credential.parentFile,"keep-settings").apply {writeText("keep")}
        var saved: Boolean?=null
        val controller=AntigravityAuthController(app,true,"person@example.com") {value,_->saved=value}
        assertEquals(AntigravityAuthStatus.SIGNED_IN,controller.state.value.status)
        controller.logout()
        assertFalse(credential.exists());assertTrue(sibling.exists())
        assertEquals(false,saved);assertEquals(AntigravityAuthStatus.SIGNED_OUT,controller.state.value.status)
    }
    @Test fun cancelIsVisibleAndDoesNotEraseAnExistingCredential() {
        credential.parentFile.mkdirs();credential.writeText("opaque-test-fixture")
        val controller=AntigravityAuthController(app,false,"") {_,_->}
        controller.cancel()
        assertEquals(AntigravityAuthStatus.SIGNED_OUT,controller.state.value.status)
        assertTrue(controller.state.value.message!!.contains("cancelled"));assertTrue(credential.exists())
    }
    @Test fun missingCliAndBrowserFailuresAreActionableAndNeverSignedIn() = runBlocking {
        val controller=AntigravityAuthController(app,false,"") {_,_->}
        controller.beginLogin()
        assertEquals(AntigravityAuthStatus.ERROR,controller.state.value.status)
        controller.browserLaunchFailed()
        assertTrue(controller.state.value.message!!.contains("copy the sign-in link"))
        assertNotEquals(AntigravityAuthStatus.SIGNED_IN,controller.state.value.status)
    }
}
