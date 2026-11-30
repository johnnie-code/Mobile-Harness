package com.jarves.mh.connections

import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Streamable HTTP JSON/SSE MCP with session propagation. Command/stdio transports are unavailable. */
class McpClient(private val http: IntegrationClient) {
    private val ids=AtomicLong()
    fun call(c: Connection, method: String, params: JSONObject = JSONObject()): JSONObject {
        val response=http.request(c,headers=headers(c),responseHeaders={ connection -> connection.getHeaderField("Mcp-Session-Id")?.let { sessions[c.id]=it } },method="POST",body=JSONObject().put("jsonrpc","2.0").put("id",ids.incrementAndGet()).put("method",method).put("params",params))
        if(response.has("error")) throw IntegrationFailure("MCP RPC error ${response.optJSONObject("error")?.optInt("code")}; verify tool name/arguments and server permissions")
        return response.getJSONObject("result")
    }
    fun tools(c: Connection): JSONObject {
        sessions.remove(c.id)
        call(c,"initialize",JSONObject().put("protocolVersion","2025-03-26").put("capabilities",JSONObject()).put("clientInfo",JSONObject().put("name","Mobile-Harness").put("version","1")))
        http.request(c,headers=headers(c),method="POST",body=JSONObject().put("jsonrpc","2.0").put("method","notifications/initialized"))
        return call(c,"tools/list")
    }
    private fun headers(c: Connection)=buildMap { put("MCP-Protocol-Version","2025-03-26"); sessions[c.id]?.let {put("Mcp-Session-Id",it)} }
    companion object { private val sessions=java.util.concurrent.ConcurrentHashMap<String,String>() }
}
