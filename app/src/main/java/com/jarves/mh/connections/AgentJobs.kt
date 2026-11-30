package com.jarves.mh.connections

import android.content.Context
import android.app.*
import androidx.work.*
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class JobSpec(val id: String, val prompt: String, val delayMinutes: Long, val repeatMinutes: Long, val project: String="", val operation: String="provider") {
    init { require(operation in setOf("provider","terminal","build")); require(operation=="provider" || project.isNotBlank()); require(prompt.isNotBlank()); require(delayMinutes>=0); require(repeatMinutes==0L || repeatMinutes>=15) }
    fun json()=JSONObject().put("id",id).put("prompt",prompt).put("delay",delayMinutes).put("repeat",repeatMinutes).put("project",project).put("operation",operation)
    companion object { fun parse(j: JSONObject)=JobSpec(j.getString("id"),j.getString("prompt"),j.getLong("delay"),j.getLong("repeat"),j.optString("project"),j.optString("operation","provider")) }
}
object AgentJobs {
    fun schedule(context: Context, job: JobSpec) {
        val input=workDataOf("id" to job.id)
        val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val work=WorkManager.getInstance(context)
        WorkspaceRecords.at(context.filesDir).put("jobs",job.json().put("status","scheduled"))
        if(job.repeatMinutes==0L) work.enqueueUniqueWork(job.id,ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AgentJobWorker>().setInputData(input).setInitialDelay(job.delayMinutes,TimeUnit.MINUTES).setConstraints(constraints).build())
        else work.enqueueUniquePeriodicWork(job.id,ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<AgentJobWorker>(job.repeatMinutes,TimeUnit.MINUTES).setInputData(input).setInitialDelay(job.delayMinutes,TimeUnit.MINUTES).setConstraints(constraints).build())
    }
    fun cancel(context: Context,id: String) {
        WorkManager.getInstance(context).cancelUniqueWork(id)
        val records=WorkspaceRecords.at(context.filesDir)
        records.rows("jobs").find { it.optString("id")==id }?.let { records.put("jobs",it.put("status","cancelled")) }
    }
}
class AgentJobWorker(context: Context,params: WorkerParameters): CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val records=WorkspaceRecords.at(applicationContext.filesDir)
        val id=inputData.getString("id") ?: return@withContext Result.failure()
        val row=records.rows("jobs").find { it.optString("id")==id } ?: return@withContext Result.failure()
        if(row.optString("status")=="cancelled") return@withContext Result.success()
        val history=JSONObject().put("id",UUID.randomUUID().toString()).put("job",id).put("time",System.currentTimeMillis()).put("status","running")
        records.put("job-history",history)
        try {
            val native=row.optString("operation","provider")!="provider"
            val output=if(native) ProjectOperations.execute(applicationContext as android.app.Application,row.getString("project"),row.getString("operation"),row.getString("prompt")) else RoutedGateway(ConnectionStore(File(applicationContext.filesDir,"connections.json")),ProviderGateway(IntegrationClient(ApiKeyVault(applicationContext)))).complete(row.getString("prompt")).first
            records.put("job-history",history.put("status","succeeded").put("output",output.take(16000)))
            records.put("jobs",row.put("status",if(row.optLong("repeat")==0L) "completed" else "scheduled"))
            notify("Scheduled task completed")
            Result.success()
        } catch(e: kotlinx.coroutines.CancellationException) {
            records.put("job-history",history.put("status","interrupted")); throw e
        } catch(e: Exception) {
            records.put("job-history",history.put("status","failed").put("error",e.javaClass.simpleName))
            records.put("jobs",row.put("status",if(row.optLong("repeat")==0L) "failed" else "scheduled"))
            notify("Scheduled task failed; see Connections history")
            Result.failure()
        }
    }
    private fun notify(text: String) { runCatching {
        val manager=applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("agent-jobs","Agent jobs",NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(id.hashCode(),Notification.Builder(applicationContext,"agent-jobs").setSmallIcon(android.R.drawable.stat_notify_sync).setContentTitle("Mobile Harness").setContentText(text).build())
    } }
}
