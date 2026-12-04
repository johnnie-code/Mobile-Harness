package com.jarves.mh.runtime

import android.app.*
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.jarves.mh.MainActivity
import com.jarves.mh.R
import kotlinx.coroutines.*

/** A separate notification/stop/wakelock owner; children never overwrite the serial chat owner. */
class ParallelExecutionService: Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock?=null
    private var runId: String?=null
    private var finished=false
    override fun onBind(intent: Intent?): IBinder?=null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id=intent?.getStringExtra("run") ?: run {stopSelf();return START_NOT_STICKY}
        if(intent.action==STOP) {
            if(id==runId)scope.launch {ParallelRunController.get(this@ParallelExecutionService).stopAll(id)}
            else if(runId==null)stopSelf()
            return START_NOT_STICKY
        }
        if(runId!=null && runId!=id)return START_NOT_STICKY
        runId=id
        RuntimeExecutionService.ensureNotificationChannels(this)
        startForeground(NOTIFICATION,notification("Preparing independent worktrees…",true))
        if(wakeLock?.isHeld!=true) wakeLock=getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"com.jarves.mh:parallel-tasks").apply {acquire(90*60*1000L)}
        val controller=ParallelRunController.get(this)
        val started=runCatching {controller.launch(scope,id) {snapshot ->
            if(snapshot.active) {
                val waiting=snapshot.tasks.count {it.status==ParallelTaskStatus.WAITING}
                val detail=if(waiting>0) "$waiting waiting for your permission · open the task board" else "${snapshot.tasks.count {it.status==ParallelTaskStatus.COMPLETED}} reports ready · ${snapshot.tasks.size} tasks"
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION,notification(detail,true))
            } else if(!finished) {
                finished=true
                stopForeground(STOP_FOREGROUND_REMOVE)
                val detail=if(snapshot.error.isBlank() && snapshot.tasks.isNotEmpty() && snapshot.tasks.all {it.status==ParallelTaskStatus.COMPLETED})"Reports ready for review. Nothing was merged automatically." else "Review failed, stopped or interrupted tasks. Worktrees are retained."
                getSystemService(NotificationManager::class.java).notify(RESULT,notification(detail,false))
                stopSelf()
            }
        }}.getOrElse {controller.failStart(id);false}
        if(!started) {controller.failStart(id);finished=true;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
        return START_NOT_STICKY
    }
    private fun notification(detail: String, active: Boolean): Notification {
        val open=PendingIntent.getActivity(this,NOTIFICATION,Intent(this,MainActivity::class.java).putExtra(ParallelBoardNavigation.EXTRA,true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder=NotificationCompat.Builder(this,if(active)"runtime" else "task-results")
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("Parallel coding tasks").setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail)).setContentIntent(open).setOngoing(active)
            .setOnlyAlertOnce(true).setAutoCancel(!active).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if(active)builder.addAction(0,"Stop all",PendingIntent.getService(this,NOTIFICATION,
            Intent(this,ParallelExecutionService::class.java).setAction(STOP).putExtra("run",runId),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        return builder.build()
    }
    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf {it.isHeld}?.release();wakeLock=null
        super.onDestroy()
    }
    private companion object {const val NOTIFICATION=43;const val RESULT=44;const val STOP="com.jarves.mh.STOP_PARALLEL"}
}
