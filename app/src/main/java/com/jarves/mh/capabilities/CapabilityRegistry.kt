package com.jarves.mh.capabilities

import org.json.JSONArray
import org.json.JSONObject

data class Capability(val name: String, val description: String, val schema: JSONObject, val visible: () -> Boolean = { true }, val execute: suspend (JSONObject) -> Any)
class CapabilityRegistry {
    var refreshTools: suspend () -> Unit = {}
    private val operations = linkedMapOf<String,Capability>()
    private val aliases = mutableMapOf<String, String>()
    fun contains(name: String): Boolean = operations.containsKey(aliases[name] ?: name)
    /** Legacy invocation names are accepted but never advertised as transport tools. */
    fun registerAlias(alias: String, target: String) {
        require(Regex("^[A-Za-z0-9._-]{1,128}$").matches(alias))
        require(operations.containsKey(target) && !operations.containsKey(alias) && !aliases.containsKey(alias))
        aliases[alias] = target
    }
    fun register(op: Capability) {
        require(Regex("^[a-z0-9._-]{1,128}$").matches(op.name)) { "Invalid capability name: ${op.name}" }
        require(op.schema.optString("type") == "object") { "Capability params must be a JSON-schema object" }
        require(!operations.containsKey(op.name) && !aliases.containsKey(op.name))
        operations[op.name] = op
    }
    /** Names of every registered operation, for the endpoint ledger. Aliases are never listed. */
    fun names(): List<String> = operations.keys.toList()
    fun describe(name: String): Capability? = operations[name]
    fun tools(): JSONArray = JSONArray(operations.values.filter { it.visible() }.map { JSONObject().put("name",it.name).put("description",it.description).put("inputSchema",it.schema).put("annotations",JSONObject().put("risk","dangerous").put("exec",if(it.name.startsWith("cloudpc_")) "machine" else "app")) })
    suspend fun invoke(name: String, params: JSONObject): JSONObject = try {
        val op = operations[aliases[name] ?: name] ?: throw NoSuchElementException("Unknown capability: $name")
        validate(params, op.schema)
        JSONObject().put("ok",true).put("result",op.execute(JSONObject(params.toString())))
    } catch(e: kotlinx.coroutines.CancellationException) { throw e }
      catch(e: Exception) { JSONObject().put("ok",false).put("error",JSONObject().put("code",when(e) {
        is com.jarves.mh.pocketforge.WorkerFailure -> e.code
        is NoSuchElementException -> "NOT_FOUND"; is IllegalArgumentException, is org.json.JSONException -> "INVALID_INPUT"; else -> "EXECUTION_FAILED"
    }).put("message", e.message?.take(300) ?: e.javaClass.simpleName)) }
    companion object {
        fun schema(vararg fields: Pair<String,String>): JSONObject {
            val properties = JSONObject(); val required = JSONArray()
            fields.forEach { (key,type) -> val optional = key.endsWith("?"); val name=key.removeSuffix("?")
                properties.put(name, JSONObject().put("type",type)); if(!optional) required.put(name)
            }
            return JSONObject().put("type","object").put("properties",properties).put("required",required).put("additionalProperties",false)
        }
        fun validate(params: JSONObject, schema: JSONObject) {
            require(params.toString().length <= 131072) { "Arguments exceed 128 KiB" }
            val required = schema.getJSONArray("required")
            for(i in 0 until required.length()) require(params.has(required.getString(i))) { "Missing ${required.getString(i)}" }
            val properties = schema.getJSONObject("properties")
            params.keys().forEach { key ->
                require(properties.has(key)) { "Unknown parameter: $key" }
                val value=params.get(key)
                require(when(properties.getJSONObject(key).getString("type")) {
                    "string" -> value is String && (value.isNotBlank() || properties.getJSONObject(key).optInt("minLength",1)==0) && value.length <= 65536
                    "boolean" -> value is Boolean
                    "integer" -> value is Number && value.toDouble() == value.toLong().toDouble()
                    "object" -> value is JSONObject
                    "array" -> value is JSONArray
                    else -> false
                }) { "Invalid parameter: $key" }
            }
        }
    }
}

/** Transport-independent JSON-RPC handler; authentication is checked before parsing a request. */
class McpEndpoint(private val registry: CapabilityRegistry, private val secret: () -> String?) {
    var authorize: (String)->Boolean = {true}
    var caller: String? = null
    var callerSession: String? = null
    suspend fun handle(auth: String?, body: String): Pair<Int,JSONObject> {
        val token=secret()
        if(token.isNullOrBlank() || auth==null || !java.security.MessageDigest.isEqual(auth.toByteArray(), "Bearer $token".toByteArray()))
            return 401 to JSONObject().put("error","Unauthorized")
        var id: Any = JSONObject.NULL
        return try {
            require(body.length<=131072)
            val request=JSONObject(body); id=request.opt("id") ?: JSONObject.NULL
            require(request.optString("jsonrpc")=="2.0")
            val result: Any = when(request.getString("method")) {
                "initialize" -> JSONObject().put("protocolVersion","2024-11-05").put("capabilities",JSONObject().put("tools",JSONObject())).put("serverInfo",JSONObject().put("name","kage").put("version","pf11"))
                "notifications/initialized", "ping" -> JSONObject()
                "tools/list" -> { registry.refreshTools(); JSONObject().put("tools",org.json.JSONArray().also { allowed -> val tools=registry.tools();for(i in 0 until tools.length()) {val tool=tools.getJSONObject(i);if(authorize(tool.getString("name")))allowed.put(tool)} }) }
                "tools/call" -> {
                    val p=request.getJSONObject("params")
                    check(authorize(p.getString("name"))) {"Tool is not enabled for this agent"}
                    val output=kotlinx.coroutines.withContext(com.jarves.mh.plugins.CapabilityCaller(caller,callerSession)) {registry.invoke(p.getString("name"),p.optJSONObject("arguments") ?: JSONObject())}
                    val image=output.optJSONObject("result")?.takeIf { output.getBoolean("ok") && it.optString("mime_type")=="image/png" }
                    val textOutput=if(image==null) output else JSONObject(output.toString()).apply { getJSONObject("result").remove("data") }
                    val content=JSONArray().put(JSONObject().put("type","text").put("text",textOutput.toString()))
                    image?.let {content.put(JSONObject().put("type","image").put("mimeType","image/png").put("data",it.getString("data")))}
                    JSONObject().put("isError",!output.getBoolean("ok")).put("content",content)
                }
                else -> return 200 to JSONObject().put("jsonrpc","2.0").put("id",id).put("error",JSONObject().put("code",-32601).put("message","Method not found"))
            }
            200 to JSONObject().put("jsonrpc","2.0").put("id",id).put("result",result)
        } catch(e: Exception) { 200 to JSONObject().put("jsonrpc","2.0").put("id",id).put("error",JSONObject().put("code",-32602).put("message","Invalid request or parameters")) }
    }
}
