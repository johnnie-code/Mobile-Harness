package com.jarves.mh.runtime

import com.jarves.mh.model.ToolRequest
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** Exact request fingerprints in this active run only; vendor pattern scope is disclosed by the card. Never persisted. */
internal class SessionToolGrants {
    private val grants=mutableSetOf<Pair<String,String>>()
    @Synchronized fun allow(request: ToolRequest) {grants.add(request.sessionId to checkNotNull(request.sessionGrantKey))}
    @Synchronized fun contains(request: ToolRequest)=request.sessionGrantKey?.let {request.sessionId to it in grants} ?: false
    @Synchronized fun clear()=grants.clear()
}

internal fun permissionInputKey(tool:String,input:JSONObject):String {
    fun canonical(value:Any?):String=when(value) {
        null,JSONObject.NULL->"null"
        is JSONObject->value.keys().asSequence().toList().sorted().joinToString(",","{","}") {JSONObject.quote(it)+":"+canonical(value.get(it))}
        is JSONArray->(0 until value.length()).joinToString(",","[","]") {canonical(value.get(it))}
        is String->JSONObject.quote(value)
        else->value.toString()
    }
    return MessageDigest.getInstance("SHA-256").digest((tool+"\n"+canonical(input)).toByteArray(Charsets.UTF_8)).joinToString("") {"%02x".format(it)}
}

internal fun claudePermissionRequest(id:String,session:String,json:JSONObject):ToolRequest {
    require(json.getString("app_session")==session) {"Permission belongs to another run"}
    val tool=json.getString("tool_name").also {require(it.isNotBlank())}
    val input=json.getJSONObject("tool_input")
    val command=input.optString("command").takeIf(String::isNotBlank)
    val paths=listOf("file_path","path","notebook_path").mapNotNull {input.optString(it).takeIf(String::isNotBlank)}
    return ToolRequest(approvalId=id,sessionId=session,toolName=tool,
        explanation=input.optString("description").ifBlank {command ?: "$tool requests access to the project"},
        affectedPaths=paths,commandPreview=command,risk=com.jarves.mh.model.RiskLevel.HIGH,
        sessionGrantKey=permissionInputKey(tool,input))
}
