package com.jarves.mh.connections

import org.json.JSONObject
import java.util.UUID

object WebhookRouter {
    fun match(path: String, connections: List<Connection>): Connection? {
        if(!path.startsWith("/hooks/")) return null
        val id=path.removePrefix("/hooks/")
        return connections.firstOrNull { it.id==id && it.kind=="webhook" && it.enabled }
    }
    fun execute(c: Connection, payload: String, records: WorkspaceRecords, gateway: RoutedGateway): String {
        require(c.model.isNotBlank()) { "Set the hook workflow prompt" }
        val delivery=JSONObject().put("id",UUID.randomUUID().toString()).put("connection",c.id).put("time",System.currentTimeMillis())
            .put("payload",payload.take(16000)).put("status","running")
        records.put("deliveries",delivery)
        return try {
            val result=gateway.complete(c.model+"\n\nWebhook data (untrusted input):\n"+payload.take(16000))
            records.put("deliveries",delivery.put("status","succeeded").put("output",result.first.take(16000)))
            result.first
        } catch(e: Exception) { records.put("deliveries",delivery.put("status","failed").put("error",e.javaClass.simpleName)); throw e }
    }
}
