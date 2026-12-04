package com.jarves.mh.connections

import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

/** Parallel provider analysis only; never interleave native writers in a project. */
class AgentOrchestrator(private val store: ConnectionStore,private val http: IntegrationClient,private val records: WorkspaceRecords) {
    suspend fun run(tasks: List<String>,application: android.app.Application?=null,project: String="",operation: String="provider"): String = coroutineScope {
        require(tasks.size in 2..3)
        val agents=ModelRouter.rank(store.list(),RoutingPreference()).take(3)
        require(operation!="provider" || agents.size>=2) { "Configure at least two enabled provider connections" }
        val id=UUID.randomUUID().toString()
        fun progress(status: String,text: String) { records.put("orchestration",JSONObject().put("id",id).put("status",status).put("text",text.take(30000))) }
        progress("running","Assigned ${tasks.size} $operation tasks; native commands serialize")
        try {
            val outputs=tasks.mapIndexed { i,task -> async(Dispatchers.IO) {
                if(operation!="provider") {
                    require(application!=null)
                    return@async "Native subtask ${i+1}: " + ProjectOperations.execute(application,project,operation,task)
                }
                val agent=agents[i%agents.size].connection
                val messages=org.json.JSONArray().put(JSONObject().put("role","user").put("content","Perform this independent analysis subtask. Do not claim files were changed.\n$task"))
                "${agent.name}: "+ProviderGateway(http).complete(agent,messages)
            } }.awaitAll()
            progress("reviewing",outputs.joinToString("\n\n"))
            val review=withContext(Dispatchers.IO) { RoutedGateway(store,ProviderGateway(http)).complete("Review these independent outputs for contradictions and errors, then synthesize a final report:\n"+outputs.joinToString("\n\n")) }
            val report=outputs.joinToString("\n\n")+"\n\nReview and aggregate:\n"+review.first
            progress("succeeded",report); report
        } catch(e: Exception) { progress("failed","Run failed (${e.javaClass.simpleName}); inspect native project output before retrying"); throw e }
    }
}
