package com.jarves.mh.connections

import org.json.JSONObject

object Skills {
    fun suggest(task: String, skills: List<JSONObject>): JSONObject? {
        val words=task.lowercase().split(Regex("\\W+")).filter { it.length>3 }.toSet()
        return skills.map { it to words.count { w -> w in (it.optString("title")+" "+it.optString("prompt")).lowercase() } }
            .filter { it.second>0 }.maxByOrNull { it.second }?.first
    }
    fun execute(skill: JSONObject, task: String, store: ConnectionStore, http: IntegrationClient): String {
        val context=StringBuilder()
        val recipe=skill.optJSONArray("tools")
        if(recipe!=null) for(i in 0 until recipe.length()) {
            require(recipe.length()<=8) { "At most 8 tool steps" }
            val step=recipe.getJSONObject(i)
            val c=store.list().first { it.id==step.getString("connection") && it.kind=="mcp" && it.enabled }
            val mcp=McpClient(http); mcp.tools(c)
            context.append(mcp.call(c,"tools/call",JSONObject().put("name",step.getString("tool")).put("arguments",step.optJSONObject("arguments") ?: JSONObject())).toString().take(8000)).append('\n')
        }
        return RoutedGateway(store,ProviderGateway(http)).complete(skill.getString("prompt")+"\nTask: "+task,context=context.toString()).let { it.second+"\n"+it.first }
    }
}
