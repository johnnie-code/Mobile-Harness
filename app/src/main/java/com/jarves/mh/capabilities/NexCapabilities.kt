package com.jarves.mh.capabilities

import com.jarves.mh.nex.NexStore
import org.json.JSONArray
import org.json.JSONObject

/** Pure-JVM NEX binding, also exercised by persistence/dispatch tests. */
object NexCapabilities {
    fun install(r: CapabilityRegistry, nex: NexStore) {
        fun op(name: String, description: String, vararg fields: Pair<String,String>, run: suspend (JSONObject)->Any) =
            r.register(Capability(name,description,CapabilityRegistry.schema(*fields),execute=run))
        NexStore.kinds.forEach { kind ->
            op("nex.$kind.list","List or full-text search NEX $kind", "query?" to "string") { JSONArray(nex.list(kind,it.optString("query"))) }
            op("nex.$kind.get","Read NEX $kind item", "id" to "string") { nex.get(kind,it.getString("id")) }
            op("nex.$kind.save","Create or update NEX $kind; rich text is Markdown. data.id updates an existing item.", "data" to "object") { nex.save(kind,it.getJSONObject("data")) }
            op("nex.$kind.delete","Delete NEX $kind item", "id" to "string") { nex.delete(kind,it.getString("id")); JSONObject().put("deleted",true) }
        }
        op("nex.search","List or search all NEX collections", "query?" to "string") { p -> JSONObject().also { out -> NexStore.kinds.forEach { out.put(it,JSONArray(nex.list(it,p.optString("query")))) } } }
        op("nex.inbox.convert","Atomically triage inbox capture into notes, projects or tasks", "id" to "string", "target" to "string") { nex.convert(it.getString("id"),it.getString("target")) }
    }
}
