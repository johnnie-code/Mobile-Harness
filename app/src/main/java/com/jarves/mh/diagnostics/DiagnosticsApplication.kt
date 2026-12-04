package com.jarves.mh.diagnostics

import android.app.Application
import android.os.Process
import kotlin.system.exitProcess

class DiagnosticsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Do not attempt UI work in a dying process. The next launch opens a small
            // native activity before Compose or project/config initialization runs.
            runCatching { CrashReport(filesDir).record(thread, error, "${com.jarves.mh.BuildConfig.VERSION_NAME} (${com.jarves.mh.BuildConfig.VERSION_CODE})") }
            if (previous != null) previous.uncaughtException(thread, error)
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }
}
