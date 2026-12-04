package com.jarves.mh.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.jarves.mh.connections.*
import org.json.JSONObject
import androidx.compose.ui.platform.LocalContext
import com.jarves.mh.capabilities.capability

@Composable fun CloudConnectionContent(c: Connection,http: IntegrationClient,busy: Boolean,run: (suspend () -> String) -> Unit) {
    val context=LocalContext.current
    var resource by remember(c.id) {mutableStateOf(c.model)}
    var logId by remember(c.id) {mutableStateOf("")}
    var owner by remember(c.id) {mutableStateOf("")}
    var payload by remember(c.id) {mutableStateOf(if(c.kind=="render") "{\"clearCache\":\"do_not_clear\"}" else "{}")}
    var path by remember(c.id) {mutableStateOf("/projects")}
    var method by remember(c.id) {mutableStateOf("GET")}
    KageCard(Modifier.fillMaxWidth()) {
    WorkbenchHeading("Connected services", "Deployments & logs", "Inspect projects, deploy code and query your cloud provider.")
    OutlinedTextField(resource,{resource=it},label={Text("Project / service ID")})
    TextButton(enabled=!busy && c.enabled,onClick={run {capability(context,"cloud.list",JSONObject().put("connectionId",c.id)).toString()}}) {Text("List projects / services")}
    TextButton(enabled=!busy && c.enabled && resource.isNotBlank(),onClick={run {http.request(c,CloudIntegration.deployments(c.kind,resource)).toString()}}) {Text(if(c.kind=="supabase") "List deployed functions" else "List deployments")}
    if(c.kind=="supabase") Text("Supabase deployment needs a multipart function bundle; deployment and SQL log adapters are unavailable. Use the native CLI for those operations.")
    OutlinedTextField(payload,{payload=it},label={Text("Vendor deployment/request JSON (Vercel needs name + gitSource)")})
    if(c.kind!="supabase") TextButton(enabled=!busy && c.enabled && resource.isNotBlank(),onClick={run {capability(context,"cloud.deploy",JSONObject().put("connectionId",c.id).put("resourceId",resource).put("payload",JSONObject(payload))).toString()}}) {Text("Trigger deploy with JSON above")}
    if(c.kind in setOf("vercel","render")) {
        OutlinedTextField(logId,{logId=it},label={Text(if(c.kind=="vercel") "Deployment ID for logs" else "Service ID for logs")})
        if(c.kind=="render") OutlinedTextField(owner,{owner=it},label={Text("Render owner ID for logs")})
        TextButton(enabled=!busy && c.enabled && logId.isNotBlank(),onClick={run {http.request(c,CloudIntegration.logs(c.kind,logId,owner)).toString()}}) {Text("Fetch logs")}
    }
    Text("Vendor API request: relative paths only, same saved endpoint and token. Responses are bounded; no pagination yet. Review writes before sending.")
    OutlinedTextField(path,{path=it},label={Text("Relative API path")})
    OutlinedTextField(method,{method=it},label={Text("HTTP method: GET or POST")})
    TextButton(enabled=!busy && c.enabled,onClick={run {
        require(path.startsWith("/") && !path.startsWith("//") && method in setOf("GET","POST"))
        http.request(c,path,method,if(method=="POST") JSONObject(payload) else null).toString()
    }}) {Text("Send API request")}
    }
}
