package com.jarves.mh.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.jarves.mh.runtime.AndroidAppInstallReceiver
import com.jarves.mh.runtime.AndroidAppInstaller
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class UpdateInstallTest {
    private lateinit var context: Application
    @Before fun prepare() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("native-app-update", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun promptAndDeferralSurvivePreferenceReload() {
        assertTrue(UpdateCoordinator.claimPrompt(context, 31))
        assertFalse(UpdateCoordinator.claimPrompt(context.applicationContext, 31))
        UpdateCoordinator.defer(context, 32)
        assertFalse(UpdateCoordinator.claimPrompt(context, 32))
        assertTrue(UpdateCoordinator.claimPrompt(context, 33))
    }

    private fun result(status: Int) = Intent(context, AndroidAppInstallReceiver::class.java)
        .setAction(AndroidAppInstaller.ACTION_INSTALL_RESULT)
        .putExtra(AndroidAppInstaller.EXTRA_OPERATION_ID, "self-update:31")
        .putExtra(AndroidAppInstaller.EXTRA_LAUNCH_AFTER_INSTALL, false)
        .putExtra(PackageInstaller.EXTRA_PACKAGE_NAME, context.packageName)
        .putExtra(PackageInstaller.EXTRA_STATUS, status)

    @Test fun pendingUserActionOpensSystemConfirmation() {
        val intent = result(PackageInstaller.STATUS_PENDING_USER_ACTION)
            .putExtra(Intent.EXTRA_INTENT, Intent("test.system.confirm"))
        AndroidAppInstallReceiver().onReceive(context, intent)
        assertEquals("test.system.confirm", shadowOf(context).nextStartedActivity.action)
        assertNull(UpdateCoordinator.lastError(context))
    }

    @Test fun successCancellationAndFailureArePersisted() {
        UpdateCoordinator.beginInstall(context)
        UpdateCoordinator.installStartFailed(context, "Could not start installer")
        val prefs = context.getSharedPreferences("native-app-update", Context.MODE_PRIVATE)
        assertFalse(prefs.getBoolean("reopen", true))
        assertEquals("Could not start installer", UpdateCoordinator.lastError(context))
        AndroidAppInstallReceiver().onReceive(context, result(PackageInstaller.STATUS_SUCCESS))
        assertEquals(PackageInstaller.STATUS_SUCCESS, prefs.getInt("installStatus", -99))
        assertNull(UpdateCoordinator.lastError(context))
        for (status in listOf(PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_INVALID)) {
            AndroidAppInstallReceiver().onReceive(context,
                result(status).putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "Install failed $status"))
            assertEquals(status, prefs.getInt("installStatus", -99))
            assertEquals("Install failed $status", UpdateCoordinator.lastError(context))
        }
    }
}
