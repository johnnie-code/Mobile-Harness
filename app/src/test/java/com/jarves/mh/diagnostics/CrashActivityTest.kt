package com.jarves.mh.diagnostics

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Button
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class CrashActivityTest {
    private fun buttons(view: View): List<Button> = when (view) {
        is Button -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        else -> emptyList()
    }
    @Test fun nextLaunchShowsReportBeforeInitializingTheWorkspace() {
        val app = RuntimeEnvironment.getApplication()
        val report = CrashReport(app.filesDir)
        report.record(Thread("main"), IllegalStateException("startup failed"))
        val controller = Robolectric.buildActivity(com.jarves.mh.MainActivity::class.java).create()
        val activity = controller.get()
        assertEquals(CrashActivity::class.java.name,
            org.robolectric.Shadows.shadowOf(activity).nextStartedActivity.component!!.className)
        assertTrue(activity.isFinishing)
        assertTrue(report.hasPending())
        controller.destroy()
    }
    @Test fun reportCanBeCopiedAndDismissedWithoutDeletingTrace() {
        val app = RuntimeEnvironment.getApplication()
        val report = CrashReport(app.filesDir)
        report.record(Thread("main"), IllegalArgumentException("Invalid capability name: worker.acceptJobs"))
        val controller = Robolectric.buildActivity(CrashActivity::class.java).setup()
        val activity = controller.get()
        val controls = buttons(activity.window.decorView)
        controls.single { it.text == "Copy report" }.performClick()
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertTrue(clipboard.primaryClip!!.getItemAt(0).text.contains("worker.acceptJobs"))
        controls.single { it.text == "Share report" }.performClick()
        val chooser = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val share = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("text/plain", share.type)
        assertTrue(share.getStringExtra(Intent.EXTRA_TEXT)!!.contains("worker.acceptJobs"))
        controls.single { it.text == "Continue to app" }.performClick()
        assertFalse(report.hasPending())
        assertTrue(report.read().contains("worker.acceptJobs"))
        controller.pause().stop().destroy()
    }
}
