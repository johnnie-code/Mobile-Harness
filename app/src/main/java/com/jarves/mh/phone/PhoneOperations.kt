package com.jarves.mh.phone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal class PhoneOperations(private val context: Context) {
    fun permission(name: String)=ContextCompat.checkSelfPermission(context,name)==PackageManager.PERMISSION_GRANTED
    fun status()=JSONObject().put("call",permission(Manifest.permission.CALL_PHONE)).put("sendSms",permission(Manifest.permission.SEND_SMS))
        .put("readSms",permission(Manifest.permission.READ_SMS)).put("accessibilityConnected",PhoneAccessibilityService.current!=null)
        .put("notificationsConnected",PhoneNotificationService.current!=null)
    private fun number(value: String): String {require(value.matches(Regex("[+0-9*#,; -]{1,64}"))) {"Use a phone number of at most 64 characters."};return value}
    private suspend fun launch(intent: Intent): JSONObject=withContext(Dispatchers.Main.immediate) {
        try {context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));JSONObject().put("intentSubmitted",true).put("completionConfirmed",false)}
        catch(e: android.content.ActivityNotFoundException) {throw IllegalStateException("No installed app can open this action. Install a compatible app and retry.")}
        catch(e: SecurityException) {throw IllegalStateException("Android blocked this action. Open kage in the foreground and check Phone control permissions before retrying.")}
    }
    suspend fun call(p: JSONObject): JSONObject {
        val direct=p.optBoolean("direct",false) && permission(Manifest.permission.CALL_PHONE)
        return launch(Intent(if(direct)Intent.ACTION_CALL else Intent.ACTION_DIAL,Uri.fromParts("tel",number(p.getString("number")),null)))
            .put("mode",if(direct)"call requested" else "dialer; owner must confirm")
    }
    suspend fun sms(p: JSONObject): JSONObject {
        val recipient=number(p.getString("number"));val text=p.getString("text")
        require(text.length<=16000) {"SMS is limited to 16,000 characters per request; carrier charges may apply."}
        if(!permission(Manifest.permission.SEND_SMS))return launch(Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",recipient,null)).putExtra("sms_body",text)).put("mode","SMS composer; owner must confirm")
        @Suppress("DEPRECATION") val manager=SmsManager.getDefault()
        val parts=manager.divideMessage(text)
        manager.sendMultipartTextMessage(recipient,null,parts,null,null)
        return JSONObject().put("submitted",true).put("parts",parts.size).put("deliveryConfirmed",false)
    }
    fun readSms(p: JSONObject): JSONArray {
        check(permission(Manifest.permission.READ_SMS)) {"SMS reading is not granted by Android. Request it in Settings → Phone control; some installers/devices restrict SMS access."}
        val limit=p.optInt("limit",20);require(limit in 1..100)
        val rows=JSONArray()
        context.contentResolver.query(Uri.parse("content://sms/inbox"),arrayOf("_id","address","body","date"),null,null,"date DESC")?.use {cursor->
            while(rows.length()<limit && cursor.moveToNext())rows.put(JSONObject().put("id",cursor.getString(0)).put("number",cursor.getString(1)).put("text",cursor.getString(2)).put("at",cursor.getLong(3)))
        } ?: error("The SMS provider is unavailable on this device.")
        return rows
    }
    private fun accessibility()=checkNotNull(PhoneAccessibilityService.current) {"Enable kage Phone control in Android Accessibility settings, return to kage and retry."}
    suspend fun tap(p: JSONObject): JSONObject=withContext(Dispatchers.Main.immediate) {
        val x=p.getInt("x");val y=p.getInt("y");val display=context.resources.displayMetrics
        require(x in 0 until display.widthPixels && y in 0 until display.heightPixels) {"Tap coordinates must be inside the current display."}
        JSONObject().put("completed",accessibility().tap(x.toFloat(),y.toFloat()))
    }
    suspend fun tree(): JSONArray=withContext(Dispatchers.Main.immediate) {accessibility().tree()}
    suspend fun screenshot(): JSONObject=withContext(Dispatchers.Main.immediate) {
        val bytes=accessibility().capture();check(bytes.size<=5*1024*1024) {"Screenshot exceeds the transport image limit. Use paired ADB screencap to a file instead."}
        JSONObject().put("mime_type","image/png").put("data",android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP))
    }
    suspend fun openApp(p: JSONObject): JSONObject {
        val name=p.getString("package");require(name.matches(Regex("[A-Za-z][A-Za-z0-9_.]{1,199}")))
        return launch(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(name))
    }
    fun notifications()=checkNotNull(PhoneNotificationService.current) {"Enable kage in Android Notification access settings, return to kage and retry."}.snapshot()
    suspend fun messaging(p: JSONObject): JSONObject {
        val uri=Uri.parse(p.getString("uri"))
        require((uri.scheme=="https" && uri.host=="wa.me" && uri.userInfo==null && uri.port==-1) || uri.scheme=="tg") {"Only https://wa.me/… and tg://… links are supported."}
        return launch(Intent(Intent.ACTION_VIEW,uri))
    }
}
