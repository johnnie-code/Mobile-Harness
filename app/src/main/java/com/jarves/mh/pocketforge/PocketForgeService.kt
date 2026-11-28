package com.jarves.mh.pocketforge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.jarves.mh.MainActivity
import com.jarves.mh.R
import com.jarves.mh.runtime.RuntimeInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the PocketForge worker alive while the phone is in a pocket.
 *
 * The worker is a network loop, so the service is a data-sync foreground service with a
 * wake lock. Stopping it is one notification action, and the app never starts it on its
 * own: an owner opts in from settings.
 */
class PocketForgeService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var scope: CoroutineScope? = null
    private var worker: PocketForgeWorker? = null
    private var running = false

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_STOP -> {
                worker?.stop()
                PocketForgeConfig.setEnabled(this, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                finish()
            }
            else -> start()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        if (running) return
        val config = PocketForgeConfig.load(this)
        if (!config.isConfigured) {
            notify(
                RESULT_NOTIFICATION_ID,
                "PocketForge not configured",
                "Add the service URL and forge token in Settings first.",
                failed = true,
            )
            stopSelf()
            return
        }
        val installer = RuntimeInstaller(applicationContext)
        if (!installer.isInstalled()) {
            notify(
                RESULT_NOTIFICATION_ID,
                "PocketForge needs the Linux runtime",
                "Finish the guided setup before starting the worker.",
                failed = true,
            )
            stopSelf()
            return
        }
        running = true
        PocketForgeConfig.setEnabled(this, true)
        startForeground(RUNNING_NOTIFICATION_ID, runningNotification("Connecting to ${config.endpoint}", includeStop = true))
        acquireWakeLock()
        val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = workerScope
        val active = PocketForgeWorker(applicationContext, config, installer) { state ->
            getSystemService(NotificationManager::class.java).notify(
                RUNNING_NOTIFICATION_ID,
                runningNotification(state, includeStop = true),
            )
        }
        worker = active
        workerScope.launch {
            try {
                active.run()
            } finally {
                finish()
            }
        }
    }

    private fun finish() {
        running = false
        worker = null
        scope?.cancel()
        scope = null
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun runningNotification(detail: String, includeStop: Boolean): android.app.Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PocketForge worker")
            .setContentText(detail)
            .setContentIntent(openAppIntent())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (includeStop) {
            val stopIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, PocketForgeService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, "Stop", stopIntent)
        }
        return builder.build()
    }

    private fun notify(id: Int, title: String, detail: String, failed: Boolean) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setCategory(if (failed) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_STATUS)
            .build()
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        4,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "com.jarves.mh:pocketforge-worker")
            .apply { acquire(MAX_WAKE_LOCK_MILLIS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        worker?.stop()
        scope?.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.jarves.mh.POCKETFORGE_START"
        const val ACTION_STOP = "com.jarves.mh.POCKETFORGE_STOP"
        private const val CHANNEL_ID = "pocketforge"
        private const val RUNNING_NOTIFICATION_ID = 51
        private const val RESULT_NOTIFICATION_ID = 52
        private const val MAX_WAKE_LOCK_MILLIS = 6 * 60 * 60 * 1_000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, PocketForgeService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, PocketForgeService::class.java).setAction(ACTION_STOP))
        }

        fun ensureChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "PocketForge worker", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Keeps this device available as a PocketForge worker"
                },
            )
        }
    }
}
