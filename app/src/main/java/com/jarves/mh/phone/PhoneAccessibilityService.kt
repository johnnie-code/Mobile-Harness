package com.jarves.mh.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Only the owner can enable this Android service; the app never changes secure settings. */
class PhoneAccessibilityService: AccessibilityService() {
    override fun onServiceConnected() {current=this}
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() {if(current===this)current=null;super.onDestroy()}
    internal suspend fun tap(x: Float,y: Float): Boolean=suspendCancellableCoroutine {continuation ->
        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(Path().apply {moveTo(x,y)},0,70)).build()
        val accepted=dispatchGesture(gesture,object: GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {if(continuation.isActive)continuation.resume(true)}
            override fun onCancelled(gestureDescription: GestureDescription?) {if(continuation.isActive)continuation.resume(false)}
        },null)
        if(!accepted && continuation.isActive)continuation.resume(false)
    }
    internal fun tree(): JSONArray {
        val rows=JSONArray();val root=rootInActiveWindow ?: error("No accessible foreground window. Unlock the phone and retry.")
        fun visit(node: android.view.accessibility.AccessibilityNodeInfo,depth: Int) {
            if(rows.length()>=500 || depth>30)return
            val bounds=android.graphics.Rect();node.getBoundsInScreen(bounds)
            rows.put(JSONObject().put("package",node.packageName?.toString().orEmpty()).put("class",node.className?.toString().orEmpty())
                .put("text",if(node.isPassword) "[password]" else node.text?.toString().orEmpty().take(2000))
                .put("description",if(node.isPassword) "" else node.contentDescription?.toString().orEmpty().take(2000))
                .put("bounds",bounds.flattenToString()).put("clickable",node.isClickable).put("enabled",node.isEnabled))
            for(i in 0 until node.childCount) {val child=node.getChild(i) ?: continue;try {visit(child,depth+1)} finally {@Suppress("DEPRECATION") child.recycle()}}
        }
        try {visit(root,0)} finally {@Suppress("DEPRECATION") root.recycle()}
        return rows
    }
    internal suspend fun capture(): ByteArray {
        check(Build.VERSION.SDK_INT>=30) {"Accessibility screenshots require Android 11 or newer. Use paired ADB screencap instead."}
        return suspendCancellableCoroutine {continuation ->
            takeScreenshot(Display.DEFAULT_DISPLAY,mainExecutor,object: TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val buffer=result.hardwareBuffer
                    try {
                        val hardware=Bitmap.wrapHardwareBuffer(buffer,result.colorSpace) ?: error("Couldn’t read screenshot pixels.")
                        try {
                            val bitmap=hardware.copy(Bitmap.Config.ARGB_8888,false) ?: error("Couldn’t copy screenshot pixels.")
                            try {val bytes=java.io.ByteArrayOutputStream().use {out->check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()};if(continuation.isActive)continuation.resume(bytes)} finally {bitmap.recycle()}
                        } finally {hardware.recycle()}
                    } catch(e: Exception) {if(continuation.isActive)continuation.resumeWithException(e)} finally {buffer.close()}
                }
                override fun onFailure(errorCode: Int) {if(continuation.isActive)continuation.resumeWithException(IllegalStateException("Android refused screenshot (code $errorCode). Unlock the phone and retry; secure windows cannot be captured."))}
            })
        }
    }
    companion object {@Volatile internal var current: PhoneAccessibilityService?=null;private set}
}
