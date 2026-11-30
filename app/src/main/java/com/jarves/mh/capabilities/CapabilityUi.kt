package com.jarves.mh.capabilities

import android.app.Application
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Shared UI entry point. Structured registry errors are surfaced by the existing UI error handlers. */
suspend fun capability(context: Context, name: String, params: JSONObject = JSONObject()): Any = withContext(Dispatchers.IO) {
    val response=AppCapabilities.get(context.applicationContext as Application).invoke(name,params)
    check(response.optBoolean("ok")) { response.getJSONObject("error").toString() }
    response.get("result")
}
