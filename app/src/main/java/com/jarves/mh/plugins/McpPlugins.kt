package com.jarves.mh.plugins

import android.content.Context
import com.jarves.mh.data.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

class CapabilityCaller(val agent: String?, val session: String? = null) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<CapabilityCaller>
}

data class McpPlugin(val id: String, val name: String, val url: String, val tools: JSONArray, val headerNames: List<String>) {
    fun json()=JSONObject().put("id",id).put("name",name).put("url",url).put("tools",tools).put("headerNames",JSONArray(headerNames))
}
data class McpImport(val name: String,val url: String,val headers: Map<String,String>)

/** Only HTTP MCP servers are imported: configuration is data, never an installer command. */
object McpPluginConfig {
    fun parse(input: String, name: String=""): List<McpImport> {
        val value=input.trim()
        require(value.isNotEmpty() && value.length<=65536) {"Enter a URL or MCP JSON (up to 64 KiB)"}
        fun entry(label: String,data: JSONObject): McpImport {
            require(!data.has("command")) {"stdio MCP commands are not supported here. Enter a Streamable HTTP server URL."}
            val uri=URI(data.getString("url"))
            require(uri.scheme=="https" || (uri.scheme=="http" && uri.host in listOf("127.0.0.1","localhost","[::1]","::1"))) {"Use HTTPS, or HTTP on loopback only"}
            require(!uri.host.isNullOrBlank() && uri.userInfo==null && uri.fragment==null) {"Invalid server URL; put credentials in headers"}
            val headers=mutableMapOf<String,String>();val raw=data.optJSONObject("headers") ?: JSONObject()
            raw.keys().forEach {key ->
                require(Regex("[A-Za-z0-9-]{1,100}").matches(key) && key.lowercase() !in listOf("host","content-length","connection","accept","content-type","mcp-session-id","mcp-protocol-version")) {"Unsupported header: $key"}
                val header=raw.getString(key);require(!header.contains('\r') && !header.contains('\n') && header.length<=8192) {"Invalid header value"};headers[key]=header
            }
            val title=label.trim().ifBlank {uri.host}
            require(title.length<=100) {"Plugin name is too long"}
            return McpImport(title,uri.toASCIIString(),headers)
        }
        if(!value.startsWith("{")) return listOf(entry(name,JSONObject().put("url",value)))
        val json=JSONObject(value)
        val servers=json.optJSONObject("mcpServers")
        return if(servers==null) listOf(entry(name.ifBlank {json.optString("name")},json)) else {
            require(servers.length() in 1..20) {"Import 1–20 servers at a time"}
            servers.keys().asSequence().map {entry(it,servers.getJSONObject(it))}.toList()
        }
    }
    fun agent(id: String)=when(id) {"claude-code"->"claude";"deepseek-harness"->"deepseek";else->id}
}

class McpPluginStore(private val context: Context) {
    private val file=File(context.filesDir,"mcp-plugins.json")
    private val prefs=context.getSharedPreferences("mcp-plugins",0)
    fun list(): List<McpPlugin> = synchronized(lock) {
        if(!file.isFile) return@synchronized emptyList()
        val array=JSONArray(file.readText())
        (0 until array.length()).map { val row=array.getJSONObject(it);val names=row.optJSONArray("headerNames") ?: JSONArray()
            McpPlugin(row.getString("id"),row.getString("name"),row.getString("url"),row.getJSONArray("tools"),(0 until names.length()).map {i->names.getString(i)}) }
    }
    private fun write(rows: List<McpPlugin>) {file.parentFile!!.mkdirs();val tmp=File(file.parentFile,"mcp-plugins.pending");tmp.writeText(JSONArray(rows.map {it.json()}).toString());check(tmp.renameTo(file)) {"Could not save plugins"}}
    fun add(config: McpImport, tools: JSONArray): McpPlugin = synchronized(lock) {
        val plugin=McpPlugin(UUID.randomUUID().toString(),config.name,config.url,tools,config.headers.keys.toList())
        if(config.headers.isNotEmpty()) ApiKeyVault(context).put("mcp:${plugin.id}",JSONObject(config.headers).toString())
        write(list()+plugin);plugin
    }
    fun refresh(id: String,tools: JSONArray) = synchronized(lock) {
        val names=(0 until tools.length()).map {tools.getJSONObject(it).getString("name")}.toSet()
        val prefix=":$id:tool:"
        prefs.edit().apply {prefs.all.keys.filter {it.contains(prefix) && it.substringAfter(prefix) !in names}.forEach {remove(it)}}.apply()
        write(list().map {if(it.id==id) it.copy(tools=tools) else it})
    }
    fun remove(id: String) = synchronized(lock) {write(list().filterNot {it.id==id});ApiKeyVault(context).remove("mcp:$id");prefs.edit().apply {prefs.all.keys.filter {it.contains(":$id:")}.forEach {remove(it)}}.apply()}
    fun enabled(agent: String, plugin: McpPlugin)=prefs.getBoolean("agent:${McpPluginConfig.agent(agent)}:${plugin.id}:enabled",false)
    fun enable(agent: String, plugin: McpPlugin,value: Boolean) {prefs.edit().putBoolean("agent:${McpPluginConfig.agent(agent)}:${plugin.id}:enabled",value).apply()}
    fun allowed(agent: String, plugin: McpPlugin,tool: String)=enabled(agent,plugin) && prefs.getBoolean("agent:${McpPluginConfig.agent(agent)}:${plugin.id}:tool:$tool",false)
    fun allow(agent: String,plugin: McpPlugin,tool: String,value: Boolean) {prefs.edit().putBoolean("agent:${McpPluginConfig.agent(agent)}:${plugin.id}:tool:$tool",value).apply()}
    fun anyEnabled(agent: String)=list().any {enabled(agent,it)}
    fun anyEnabled()=prefs.all.any {Regex("^agent:[^:]+:[^:]+:enabled$").matches(it.key) && it.value==true}
    fun headers(plugin: McpPlugin): Map<String,String> {
        if(plugin.headerNames.isEmpty()) return emptyMap()
        val json=JSONObject(ApiKeyVault(context).get("mcp:${plugin.id}") ?: error("Plugin credentials are missing; reimport this server"))
        return json.keys().asSequence().associateWith {json.getString(it)}
    }
    companion object {private val lock=Any()}
}

/** One MCP session per operation; no remote credentials enter agent environments or prompts. */
class HttpMcpClient(private val url: String,private val headers: Map<String,String> = emptyMap()) {
    private var session: String?=null
    private var protocol="2024-11-05"
    suspend fun tools(): JSONArray = connected {
        val tools=JSONArray();var cursor: String?=null;val seen=mutableSetOf<String>()
        do {
            val result=request("tools/list",JSONObject().apply {cursor?.let {put("cursor",it)}},2).getJSONObject("result")
            val page=result.getJSONArray("tools");require(tools.length()+page.length()<=500) {"Server has more than 500 tools"}
            for(i in 0 until page.length()) {val tool=page.getJSONObject(i);require(tool.getString("name").length in 1..128);require(tool.optJSONObject("inputSchema")!=null) {"Tool has no input schema"};tools.put(tool)}
            cursor=result.optString("nextCursor").takeIf {it.isNotBlank()};if(cursor!=null)check(seen.add(cursor!!)) {"MCP pagination repeated a cursor"}
        } while(cursor!=null)
        tools
    }
    suspend fun call(tool: String,args: JSONObject): JSONObject = connected {request("tools/call",JSONObject().put("name",tool).put("arguments",args),3).getJSONObject("result")}
    private suspend fun <T> connected(block: ()->T): T = withContext(Dispatchers.IO) {
        session=null
        val init=request("initialize",JSONObject().put("protocolVersion",protocol).put("capabilities",JSONObject()).put("clientInfo",JSONObject().put("name","kage").put("version","1.0.25")),1)
        protocol=init.getJSONObject("result").optString("protocolVersion",protocol)
        request("notifications/initialized",JSONObject(),null)
        try {block()} finally {session=null}
    }
    private fun request(method: String,params: JSONObject,id: Int?): JSONObject {
        val connection=URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects=false;connection.requestMethod="POST";connection.connectTimeout=10000;connection.readTimeout=30000;connection.doOutput=true
            connection.setRequestProperty("Content-Type","application/json");connection.setRequestProperty("Accept","application/json, text/event-stream")
            headers.forEach { (key,value)->connection.setRequestProperty(key,value) }
            session?.let {connection.setRequestProperty("Mcp-Session-Id",it);connection.setRequestProperty("MCP-Protocol-Version",protocol)}
            val body=JSONObject().put("jsonrpc","2.0").put("method",method).put("params",params).apply {id?.let {put("id",it)}}.toString().toByteArray()
            connection.setFixedLengthStreamingMode(body.size);connection.outputStream.use {it.write(body)}
            check(connection.responseCode in 200..299) {"MCP $method returned HTTP ${connection.responseCode}. Check the URL, credentials and Streamable HTTP support."}
            connection.getHeaderField("Mcp-Session-Id")?.let {session=it}
            if(id==null) return JSONObject()
            val reader=connection.inputStream.bufferedReader()
            val response=reader.use {
                if(connection.contentType?.startsWith("text/event-stream")==true) readSse(it,id) else {
                    val text=StringBuilder();val chunk=CharArray(8192)
                    while(true) {val count=it.read(chunk);if(count<0)break;text.append(chunk,0,count);require(text.length<=2097152) {"MCP response exceeds 2 MiB"}}
                    JSONObject(text.toString())
                }
            }
            check(!response.has("error")) {"MCP $method returned an error (${response.optJSONObject("error")?.optInt("code") ?: "unknown"}); inspect the server configuration."}
            require(response.optInt("id",-1)==id) {"MCP response ID did not match"}
            return response
        } finally {connection.disconnect()}
    }
    companion object {
        fun readSse(reader: java.io.BufferedReader,id: Int): JSONObject {
            var total=0;val data=StringBuilder()
            while(true) {
                val line=buildString {
                    while(true) {
                        val char=reader.read()
                        if(char<0) error("MCP stream ended before a response")
                        total++;require(total<=2097152) {"MCP stream exceeds 2 MiB"}
                        if(char==10) break
                        if(char!=13) append(char.toChar())
                    }
                }
                if(line.isEmpty()) {
                    if(data.isNotEmpty()) {val event=JSONObject(data.toString());if(event.optInt("id",-1)==id)return event;data.setLength(0)}
                } else if(line.startsWith("data:")) {if(data.isNotEmpty())data.append('\n');data.append(line.removePrefix("data:").trimStart())}
            }
        }
    }
}
