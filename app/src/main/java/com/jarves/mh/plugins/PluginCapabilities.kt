package com.jarves.mh.plugins

import android.content.Context
import com.jarves.mh.capabilities.Capability
import com.jarves.mh.capabilities.CapabilityRegistry
import kotlinx.coroutines.currentCoroutineContext
import org.json.JSONArray
import org.json.JSONObject

object PluginCapabilities {
    fun install(registry: CapabilityRegistry,context: Context) {
        val store=McpPluginStore(context)
        suspend fun agent()=currentCoroutineContext()[CapabilityCaller]?.agent ?: error("Plugins require an authenticated per-agent connection")
        suspend fun plugin(id: String): Pair<String,McpPlugin> {
            val caller=agent();val plugin=store.list().firstOrNull {it.id==id} ?: throw NoSuchElementException("Plugin not found")
            check(store.enabled(caller,plugin)) {"Plugin is disabled for this agent"};return caller to plugin
        }
        registry.register(Capability("plugins.list","List enabled MCP plugins for this agent",CapabilityRegistry.schema(),execute={
            val caller=agent();JSONArray(store.list().filter {store.enabled(caller,it)}.map {JSONObject().put("id",it.id).put("name",it.name).put("url",it.url)})
        }))
        registry.register(Capability("plugins.tools","List permitted tools and their input schemas for an enabled MCP plugin",CapabilityRegistry.schema("pluginId" to "string"),execute={ p ->
            val (caller,plugin)=plugin(p.getString("pluginId"));JSONArray((0 until plugin.tools.length()).map {plugin.tools.getJSONObject(it)}.filter {store.allowed(caller,plugin,it.getString("name"))})
        }))
        registry.register(Capability("plugins.call","Invoke a permitted MCP plugin tool. Discover its schema with plugins.tools first.",CapabilityRegistry.schema("pluginId" to "string","tool" to "string","arguments" to "object"),execute={p ->
            val (caller,plugin)=plugin(p.getString("pluginId"));val tool=p.getString("tool")
            check((0 until plugin.tools.length()).any {plugin.tools.getJSONObject(it).getString("name")==tool}) {"Unknown plugin tool"}
            check(store.allowed(caller,plugin,tool)) {"Tool permission is not granted for this agent"}
            HttpMcpClient(plugin.url,store.headers(plugin)).call(tool,p.getJSONObject("arguments"))
        }))
    }
}
