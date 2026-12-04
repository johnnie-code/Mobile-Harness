package com.jarves.mh.data

import android.content.Context
import com.jarves.mh.model.Project
import com.jarves.mh.model.ProjectChat
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Additive presentation metadata. Original chat indexes/messages are never rewritten or deleted. */
class ChatHistoryStore(context: Context, account: String = accountScope(context)) {
    companion object {
        private fun accountScope(context:Context):String=runCatching {
            val settings=com.jarves.mh.pocketforge.PocketforgeSettings(context)
            settings.endpoint.trimEnd('/')+":"+settings.token().orEmpty()
        }.getOrDefault("local")
    }
    private val prefs=context.getSharedPreferences("kage-chat-"+java.security.MessageDigest.getInstance("SHA-256").digest(account.toByteArray()).joinToString("") { "%02x".format(it) },Context.MODE_PRIVATE)
    var lastProject: String
        get()=prefs.getString("last-project","").orEmpty()
        set(value) { prefs.edit().putString("last-project",value).apply() }
    var lastChat: String
        get()=prefs.getString("last-chat","").orEmpty()
        set(value) { prefs.edit().putString("last-chat",value).apply() }
    var lastAgent: String
        get()=prefs.getString("last-agent","claude-code").orEmpty()
        set(value) { prefs.edit().putString("last-agent",value).apply() }
    fun text(id:String,field:String,default:String="")=prefs.getString("$id:$field",default).orEmpty()
    fun put(id:String,field:String,value:String) { prefs.edit().putString("$id:$field",value).apply() }
    fun putConfirmed(id:String,field:String,value:String) { check(prefs.edit().putString("$id:$field",value).commit()) { "Could not save chat metadata" } }
    fun flag(id:String,field:String)=prefs.getBoolean("$id:$field",false)
    fun flag(id:String,field:String,value:Boolean) { prefs.edit().putBoolean("$id:$field",value).apply() }
    fun title(chat:ProjectChat)=text(chat.id,"title",chat.title)
    fun visible(id:String)=!flag(id,"archived") && !flag(id,"deleted")
}
data class HistoryEntry(val project:Project,val chat:ProjectChat,val title:String,val pinned:Boolean,val match:String="")
fun historyGroup(timestamp:Long,now:Long=System.currentTimeMillis(),zone:ZoneId=ZoneId.systemDefault()):String {
    val days=ChronoUnit.DAYS.between(Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate(),Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
    return when { days<=0->"Today";days==1L->"Yesterday";days<7->"Previous 7 days";else->"Older" }
}
