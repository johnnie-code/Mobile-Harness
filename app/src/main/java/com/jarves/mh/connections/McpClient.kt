package com.jarves.mh.connections

import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/** Stateless Streamable HTTP MCP. Stateful sessions, SSE and stdio are explicitly unsupported. */
class McpClient(private val http: IntegrationClient) {
    private val ids=AtomicLong()
    fun call(c: Connection, method: String, params: JSONObject = JSONObject()): JSONObject {
        val response=http.request(c,method="POST",body=JSONObject().put("jsonrpc","2.0").put("id",ids.incrementAndGet()).put("method",method).put("params",params))
        check(!response.has("error")) { "MCP server returned an RPC error (details omitted)" }
        return response.getJSONObject("result")
    }
    fun tools(c: Connection): JSONObject {
        call(c,"initialize",JSONObject().put("protocolVersion","2025-03-26").put("capabilities",JSONObject()).put("clientInfo",JSONObject().put("name","Mobile-Harness").put("version","1")))
        http.request(c,method="POST",body=JSONObject().put("jsonrpc","2.0").put("method","notifications/initialized"))
        return call(c,"tools/list")
    }
}
