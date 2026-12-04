package com.jarves.mh.phone

import android.service.notification.NotificationListenerService
import org.json.JSONArray
import org.json.JSONObject

class PhoneNotificationService: NotificationListenerService() {
    override fun onListenerConnected() {current=this}
    override fun onListenerDisconnected() {if(current===this)current=null}
    override fun onDestroy() {if(current===this)current=null;super.onDestroy()}
    internal fun snapshot(): JSONArray = JSONArray(activeNotifications.map {row->
        JSONObject().put("key",row.key).put("package",row.packageName).put("at",row.postTime)
            .put("title",row.notification.extras.getCharSequence("android.title")?.toString().orEmpty())
            .put("text",row.notification.extras.getCharSequence("android.text")?.toString().orEmpty())
    })
    companion object {@Volatile internal var current: PhoneNotificationService?=null;private set}
}
