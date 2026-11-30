package com.jarves.mh.connections

import org.json.JSONArray
import org.json.JSONObject

class ProviderGateway(private val http: IntegrationClient) {
    fun models(c: Connection): List<String> {
        val a=http.request(c,"/models").optJSONArray("data") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).getString("id") }
    }
    fun complete(c: Connection, messages: JSONArray): String {
        require(c.model.isNotBlank()) { "Select a model" }
        val anthropic=c.kind=="anthropic"
        val body=JSONObject().put("model",c.model).put("max_tokens",1024).put("messages",messages)
        val reply=http.request(c,if(anthropic) "/messages" else "/chat/completions","POST",body)
        return if(anthropic) {
            val blocks=reply.getJSONArray("content")
            (0 until blocks.length()).map { blocks.getJSONObject(it).optString("text") }.filter { it.isNotBlank() }.joinToString("\n")
        } else reply.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }
    fun test(c: Connection): String {
        val result=complete(c,JSONArray().put(JSONObject().put("role","user").put("content","Reply OK")))
        check(result.isNotBlank()) { "Provider returned no text" }
        return "Verified: real inference returned text for ${c.model}"
    }
}
