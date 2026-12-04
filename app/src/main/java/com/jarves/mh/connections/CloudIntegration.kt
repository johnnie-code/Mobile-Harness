package com.jarves.mh.connections

import java.net.URLEncoder
object CloudIntegration {
    private fun enc(s: String)=URLEncoder.encode(s,"UTF-8").replace("+","%20")
    fun projects(kind: String)=when(kind) {"vercel" -> "/v9/projects";"render" -> "/services";"supabase" -> "/projects";else -> "/projects"}
    fun deployments(kind: String,id: String): String {require(id.isNotBlank());return when(kind) {"vercel" -> "/v6/deployments?projectId=${enc(id)}";"render" -> "/services/${enc(id)}/deploys";"supabase" -> "/projects/${enc(id)}/functions";else -> "/projects/${enc(id)}/deployments"}}
    fun deploy(kind: String,id: String): String { require(id.isNotBlank()); return when(kind) {"vercel" -> "/v13/deployments";"render" -> "/services/${enc(id)}/deploys";"supabase" -> error("Supabase function deployment requires a multipart bundle and is unavailable here");else -> "/projects/${enc(id)}/deployments"} }
    fun logs(kind: String,id: String,owner: String): String { require(id.isNotBlank());return when(kind) {"vercel" -> "/v3/deployments/${enc(id)}/events";"render" -> {require(owner.isNotBlank());"/logs?ownerId=${enc(owner)}&resource=${enc(id)}"};else -> error("Use vendor API request for log queries; no log adapter for this provider")}}
}
