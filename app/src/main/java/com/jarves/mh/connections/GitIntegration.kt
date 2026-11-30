package com.jarves.mh.connections

import java.net.URLEncoder
import org.json.JSONObject

object GitIntegration {
    private fun segment(s: String)=URLEncoder.encode(s,"UTF-8").replace("+","%20")
    fun resource(c: Connection,repo: String): String {
        require(repo.isNotBlank())
        return when(c.kind) {
            "github" -> "/repos/"+repo.split('/').joinToString("/") { segment(it) }
            "gitlab" -> "/projects/"+segment(repo)
            "bitbucket" -> "/repositories/"+repo.split('/').joinToString("/") { segment(it) }
            else -> error("Unsupported Git provider")
        }
    }
    fun listPath(kind: String)=when(kind) { "github" -> "/user/repos"; "gitlab" -> "/projects?membership=true"; "bitbucket" -> "/repositories?role=member"; else -> error("Unsupported Git provider") }
    fun branches(c: Connection,repo: String)=resource(c,repo)+when(c.kind) {"bitbucket" -> "/refs/branches"; else -> "/branches"}
    fun reviews(c: Connection,repo: String)=resource(c,repo)+when(c.kind) {"gitlab" -> "/merge_requests"; "bitbucket" -> "/pullrequests"; else -> "/pulls"}
    fun create(c: Connection,repo: String,title: String,source: String,target: String,http: IntegrationClient): JSONObject {
        require(listOf(title,source,target).none { it.isBlank() })
        val body=when(c.kind) {
            "gitlab" -> JSONObject().put("title",title).put("source_branch",source).put("target_branch",target)
            "bitbucket" -> JSONObject().put("title",title).put("source",JSONObject().put("branch",JSONObject().put("name",source))).put("destination",JSONObject().put("branch",JSONObject().put("name",target)))
            else -> JSONObject().put("title",title).put("head",source).put("base",target)
        }
        return http.request(c,reviews(c,repo),"POST",body)
    }
}
