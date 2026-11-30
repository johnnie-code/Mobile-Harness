package com.jarves.mh.connections

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import com.jarves.mh.pocketforge.DeviceLedger
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

object BrowserController {
    private var browser=WeakReference<WebView>(null)
    fun attach(view: WebView) { browser=WeakReference(view) }
    fun detach(view: WebView) { if(browser.get()===view) browser.clear() }
    fun validateUrl(url: String) {
        val uri=java.net.URI(url)
        require(uri.host!=null && uri.userInfo==null)
        require(uri.scheme=="https" || (uri.scheme=="http" && uri.host in setOf("127.0.0.1","localhost","[::1]")))
    }
    fun execute(action: JSONObject): String {
        check(Looper.myLooper()!=Looper.getMainLooper()) { "Browser commands must run off main thread" }
        val result=CompletableFuture<String>()
        Handler(Looper.getMainLooper()).post {
            try {
                val view=browser.get() ?: error("Open browser automation in Connections first")
                val selector=JSONObject.quote(action.optString("selector"))
                val js=when(action.getString("operation")) {
                    "navigate" -> { val url=action.getString("url"); validateUrl(url); view.loadUrl(url); result.complete("Navigation started; read after page load"); return@post }
                    "read" -> "JSON.stringify({url:location.href,title:document.title,text:document.body.innerText.slice(0,20000),dom:document.documentElement.outerHTML.slice(0,30000)})"
                    "click" -> "(()=>{const e=document.querySelector($selector);if(!e)throw Error('Element missing');e.click();return 'clicked'})()"
                    "type", "fill" -> "(()=>{const e=document.querySelector($selector);if(!e)throw Error('Element missing');e.focus();e.value=${JSONObject.quote(action.optString("text"))};e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}));return 'filled'})()"
                    "screenshot" -> {
                        require(view.width>0 && view.height>0 && view.width.toLong()*view.height<16000000)
                        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                        view.draw(android.graphics.Canvas(bitmap))
                        val file=File(view.context.cacheDir,"browser-${System.currentTimeMillis()}.png")
                        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }; bitmap.recycle()
                        val artifact=DeviceLedger.at(view.context.filesDir).capture(file,"browser","browser","screenshot"); file.delete()
                        result.complete(artifact.toString()); return@post
                    }
                    else -> error("Unsupported browser operation")
                }
                view.evaluateJavascript("(()=>{try{return $js}catch(e){return JSON.stringify({error:String(e)})}})()") { result.complete(it ?: "null") }
            } catch(e: Exception) { result.completeExceptionally(e) }
        }
        return result.get(20,TimeUnit.SECONDS)
    }
}
