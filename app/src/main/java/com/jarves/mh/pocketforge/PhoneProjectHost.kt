package com.jarves.mh.pocketforge

import android.app.Application
import com.jarves.mh.ui.MainViewModel
import kotlinx.coroutines.*
import org.json.JSONObject

/** One process-lifetime owner shared by the activity and explicitly started phone service. */
object PhoneProjectHost {
    private var model: MainViewModel? = null
    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Synchronized fun get(application: Application): MainViewModel =
        model ?: MainViewModel(application).also { host ->
            model = host
            runCatching { DeviceLedger.at(application.filesDir).interrupted() }
            activityScope.launch {
                var previousKey: String? = null
                var previousTail = ""
                while (isActive) {
                    delay(2000)
                    // Native agent turns outlive worker agent.start jobs. Keep their timeline live too.
                    runCatching {
                        val state = host.state.value
                        val ledger = DeviceLedger.at(application.filesDir)
                        val key = if (state.isRunning && state.taskStartedAtMillis != null) "native-${state.activeProject?.id}-${state.taskStartedAtMillis}" else null
                        if (previousKey != null && previousKey != key) ledger.event(previousKey!!, "finished", previousTail)
                        if (key != null) {
                            if (key != previousKey) ledger.begin(key, key, JSONObject().put("operation", "agent.run")
                                .put("projectId", state.activeProject?.id.orEmpty()).put("prompt", state.currentTaskRequest.orEmpty()), state.agentKind.stableId)
                            val tail = (state.liveProcess.takeLast(8).joinToString("\n") { "${it.title}: ${it.detail}" } + "\n" + state.messages.lastOrNull()?.text.orEmpty()).takeLast(8192)
                            if (key != previousKey || tail != previousTail) ledger.event(key, "executing", tail)
                            previousTail = tail
                        }
                        previousKey = key
                    }
                }
            }
        }
}
