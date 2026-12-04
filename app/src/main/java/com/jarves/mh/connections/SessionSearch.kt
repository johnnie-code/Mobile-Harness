package com.jarves.mh.connections

/** Rebuilt from durable sources on refresh; avoids a stale second copy of conversation data. */
data class SearchDocument(val id: String,val type: String,val project: String,val title: String,val text: String,val target: String="")
object SessionSearch {
    fun find(documents: List<SearchDocument>,query: String,type: String="",project: String=""): List<SearchDocument> {
        val terms=query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if(terms.isEmpty()) return emptyList()
        return documents.distinctBy { it.type+":"+it.id }.filter { doc ->
            (type.isBlank() || doc.type==type) && (project.isBlank() || doc.project==project) &&
                terms.all { it in (doc.title+" "+doc.text).lowercase() }
        }.take(100)
    }
}
