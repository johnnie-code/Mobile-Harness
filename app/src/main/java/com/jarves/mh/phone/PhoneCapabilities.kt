package com.jarves.mh.phone

import android.app.Application
import com.jarves.mh.capabilities.*
import org.json.JSONObject

internal object PhoneCapabilities {
    val operations=listOf("phone.call","phone.sms.send","phone.sms.read","phone.screen.tap","phone.screen.inspect","phone.screen.capture","phone.app.open","phone.notifications.read","phone.messaging.open","phone.adb.shell","phone.adb.disconnect")
    fun install(registry: CapabilityRegistry,app: Application) {
        val gate=PhoneControlGate.get(app);val phone=PhoneOperations(app);val adb=PhoneAdb(app)
        registry.register(Capability("phone.status","Read Android phone-control permission availability; does not grant access",CapabilityRegistry.schema(),execute={phone.status().put("enabled",gate.enabled)}))
        fun operation(name: String,description: String,vararg fields: Pair<String,String>,run: suspend (JSONObject)->Any) {
            registry.register(Capability(name,description,CapabilityRegistry.schema(*fields),execute={p->gate.run(name,p) {run(p)}}))
        }
        operation("phone.call","Request a phone call; opens dialer when CALL_PHONE is absent. Android may require foreground UI.","number" to "string","direct?" to "boolean",run=phone::call)
        operation("phone.sms.send","Submit real carrier SMS (charges may apply); opens composer if SEND_SMS is absent. Submission is not delivery confirmation.","number" to "string","text" to "string",run=phone::sms)
        operation("phone.sms.read","Read recent SMS inbox messages after Android READ_SMS and explicit agent consent","limit?" to "integer") {phone.readSms(it)}
        operation("phone.screen.tap","Tap current display using the owner-enabled AccessibilityService","x" to "integer","y" to "integer",run=phone::tap)
        operation("phone.screen.inspect","Read bounded accessible foreground nodes; password text is excluded") {phone.tree()}
        operation("phone.screen.capture","Capture real display PNG through AccessibilityService on Android 11+; secure windows remain protected") {phone.screenshot()}
        operation("phone.app.open","Open an installed visible launchable package; no completion claim","package" to "string",run=phone::openApp)
        operation("phone.notifications.read","Read current notifications from the owner-enabled NotificationListenerService") {phone.notifications()}
        operation("phone.messaging.open","Open a WhatsApp wa.me or Telegram tg:// link; never claims a message was sent","uri" to "string",run=phone::messaging)
        operation("phone.adb.shell","Run a real shell command on an Android Wi-Fi target paired/connected in Settings → Phone control. Uses the app’s native ADB client/private Unix socket. Supports input tap, am start and screencap with shell permissions.","target" to "string","command" to "string") {p->adb.shell(p.getString("target"),p.getString("command"))}
        operation("phone.adb.disconnect","Disconnect this app’s paired ADB connections; pairing keys remain until Android forgets them") {JSONObject().put("output",adb.disconnect())}
    }
}
