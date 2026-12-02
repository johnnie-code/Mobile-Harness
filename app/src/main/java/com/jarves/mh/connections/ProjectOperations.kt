package com.jarves.mh.connections

import android.app.Application
import com.jarves.mh.kage.PhoneProjectHost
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
            PhoneProjectHost.get(application).executePhoneProject(JSONObject().put("projectId",project).put("operation",operation)
                .put("command",command).put("timeoutMs",300000)).toString()
        }
    }
}
