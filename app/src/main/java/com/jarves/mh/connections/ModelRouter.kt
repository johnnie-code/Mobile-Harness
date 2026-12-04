package com.jarves.mh.connections

import org.json.JSONArray
import org.json.JSONObject

data class RoutingPreference(val goal: String = "balanced", val preferredId: String = "")
data class RouteChoice(val connection: Connection, val reason: String)
object ModelRouter {
    fun rank(connections: List<Connection>, preference: RoutingPreference): List<RouteChoice> =
        connections.filter { it.enabled && it.kind in setOf("openai","anthropic") && it.model.isNotBlank() }
            .sortedWith(compareByDescending<Connection> { it.id==preference.preferredId }
                .thenBy { when(preference.goal) { "speed" -> if(listOf("mini","flash","haiku").any { w -> w in it.model.lowercase() }) 0 else 1
                    "complexity" -> if(listOf("sonnet","opus","pro","gpt-4.1").any { w -> w in it.model.lowercase() }) 0 else 1
                    "cost" -> if(listOf("free","mini","flash","haiku").any { w -> w in it.model.lowercase() }) 0 else 1
                    else -> 0 } }.thenBy { it.priority }.thenBy { it.id })
            .map { RouteChoice(it,"${preference.goal} preference; model-name heuristic, priority ${it.priority}" + if(it.id==preference.preferredId) "; explicitly preferred" else "") }
}
class RoutedGateway(private val store: ConnectionStore, private val gateway: ProviderGateway) {
    fun complete(prompt: String, preference: RoutingPreference=RoutingPreference(), context: String=""): Pair<String,String> {
        val attempts=mutableListOf<String>()
        for(choice in ModelRouter.rank(store.list(),preference).take(3)) {
            val c=choice.connection
            val messages=JSONArray().put(JSONObject().put("role","user").put("content", listOf(context,prompt).filter { it.isNotBlank() }.joinToString("\n\n")))
            try { return gateway.complete(c,messages) to "${c.name} / ${c.model}: ${choice.reason}. Failed earlier: ${attempts.joinToString()}" }
            catch(e: Exception) { attempts += "${c.name} (${e.javaClass.simpleName})" }
        }
        error("No provider succeeded (at most 3 attempts). Attempts: ${attempts.joinToString().ifBlank { "no enabled model configured" }}")
    }
}
