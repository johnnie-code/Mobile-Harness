package com.jarves.mh.connections

import android.app.Application
import com.jarves.mh.pocketforge.PhoneProjectHost
import com.jarves.mh.pocketforge.PocketforgeWorkerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

object ProjectOperations {
    private val mutex=Mutex()
    suspend fun execute(application: Application,project: String,operation: String,command: String): String = mutex.withLock {
        require(operation in setOf("terminal","build")); require(project.isNotBlank() && command.isNotBlank())
        withContext(Dispatchers.Main.immediate) {
            check(!PocketforgeWorkerService.isRunning.value) { "Stop the PocketForge worker before scheduled/native orchestration commands" }
            PhoneProjectHost.get(application).executePhoneProject(JSONObject().put("projectId",project).put("operation",operation)
                .put("command",command).put("timeoutMs",300000)).toString()
        }
    }
}
