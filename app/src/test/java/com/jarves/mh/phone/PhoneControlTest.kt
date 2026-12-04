package com.jarves.mh.phone

import android.Manifest
import android.content.Intent
import com.jarves.mh.capabilities.AgentToolSessions
import com.jarves.mh.plugins.CapabilityCaller
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[34])
class PhoneControlTest {
    private val context get()=RuntimeEnvironment.getApplication()
    @Before fun reset() {
        context.getSharedPreferences("phone-control",0).edit().clear().commit()
        context.getSharedPreferences("capability-tools",0).edit().clear().putBoolean("enabled",true).putBoolean("mimo",true).commit()
        File(context.filesDir,"phone-control").deleteRecursively()
        shadowOf(context).denyPermissions(Manifest.permission.CALL_PHONE,Manifest.permission.SEND_SMS,Manifest.permission.READ_SMS)
    }
    @Test fun leasesUseDistinctTokensAndRejectRotationClosureAndWrongHeaders() {
        val first=AgentToolSessions.open("mimo","root");val second=AgentToolSessions.open("mimo","root")
        try {
            assertNotEquals(first.token,second.token);assertEquals(64,first.token.length)
            assertEquals(first,AgentToolSessions.resolve("Bearer ${first.token}","root"))
            assertNull(AgentToolSessions.resolve("Bearer ${first.token}","rotated"));assertNull(AgentToolSessions.resolve(null,"root"));assertNull(AgentToolSessions.resolve("Bearer wrong","root"))
            AgentToolSessions.close(first);assertNull(AgentToolSessions.resolve("Bearer ${first.token}","root"));assertEquals(second,AgentToolSessions.resolve("Bearer ${second.token}","root"))
        } finally {AgentToolSessions.close(first);AgentToolSessions.close(second)}
    }
    @Test fun missingOsPermissionsOpenRealDialerAndComposerWithoutClaimingCompletion()=runBlocking {
        val phone=PhoneOperations(context)
        val call=phone.call(JSONObject().put("number","+15551234567").put("direct",true))
        assertFalse(call.getBoolean("completionConfirmed"));assertEquals(Intent.ACTION_DIAL,shadowOf(context).nextStartedActivity.action)
        val sms=phone.sms(JSONObject().put("number","+15551234567").put("text","Owner-approved draft"))
        val intent=shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO,intent.action);assertEquals("Owner-approved draft",intent.getStringExtra("sms_body"));assertFalse(sms.getBoolean("completionConfirmed"))
        assertTrue(runCatching {phone.readSms(JSONObject())}.exceptionOrNull()?.message.orEmpty().contains("not granted"))
    }
    @Test fun unavailableServicesAndInvalidMessagingLinksFailHonestly()=runBlocking {
        val phone=PhoneOperations(context)
        assertFalse(phone.status().getBoolean("accessibilityConnected"))
        assertTrue(runCatching {phone.notifications()}.exceptionOrNull()?.message.orEmpty().contains("Notification access"))
        assertTrue(runCatching {phone.messaging(JSONObject().put("uri","https://example.invalid"))}.isFailure)
        assertNull(shadowOf(context).nextStartedActivity)
    }
    @Test fun explicitOnceIsConsumedAndDenyDoesNotExecuteOrLogPayload()=runBlocking {
        withTimeout(5000) {
            val gate=PhoneControlGate(context);gate.enabled=true;var executed=0
            suspend fun request()=withContext(CapabilityCaller("mimo")) {gate.run("phone.call",JSONObject().put("number","private-number")) {executed++}}
            val first=async {request()};val card=gate.pending.first {it.isNotEmpty()}.single();assertEquals(0,executed)
            gate.decide(card.id,PhoneDecision.ONCE);first.await();assertEquals(1,executed)
            val second=async {runCatching {request()}};val next=gate.pending.first {it.isNotEmpty()}.single()
            gate.decide(next.id,PhoneDecision.DENY);assertTrue(second.await().isFailure);assertEquals(1,executed)
            assertFalse(gate.history().toString().contains("private-number"));assertTrue(gate.pending.value.isEmpty())
        }
    }
    @Test fun revokedSessionCannotExecuteAfterConsentAndCorruptAuditBlocksSideEffects()=runBlocking {
        withTimeout(5000) {
            val gate=PhoneControlGate(context);gate.enabled=true;var executed=false
            val lease=AgentToolSessions.open("mimo","")
            val waiting=async {runCatching {withContext(CapabilityCaller("mimo",lease.id)) {gate.run("phone.call",JSONObject()) {executed=true}}}}
            val card=gate.pending.first {it.isNotEmpty()}.single();AgentToolSessions.close(lease);gate.decide(card.id,PhoneDecision.ONCE)
            assertTrue(waiting.await().isFailure);assertFalse(executed)
            File(context.filesDir,"phone-control/audit.json").writeText("broken")
            val next=async {runCatching {withContext(CapabilityCaller("mimo")) {gate.run("phone.call",JSONObject()) {executed=true}}}}
            val nextCard=gate.pending.first {it.isNotEmpty()}.single();gate.decide(nextCard.id,PhoneDecision.ONCE)
            assertTrue(next.await().isFailure);assertFalse(executed)
            assertEquals("broken",File(context.filesDir,"phone-control/audit.json").readText())
            gate.archiveAudit();assertTrue(File(context.filesDir,"phone-control/archives").walk().any {it.isFile && it.readText()=="broken"})
        }
    }
    @Test fun adbEndpointsCannotInjectArgumentsAndPortBoundariesAreValidated() {
        listOf("127.0.0.1:1","192.168.1.2:65535","phone.local:37001","[::1]:5555").forEach {PhoneAdb.validateEndpoint(it)}
        listOf("-s bad","localhost:0","localhost:65536","localhost:5555;id","localhost:5555 --help","/tmp/adb.sock","127.0.0.1").forEach {assertTrue(it,runCatching {PhoneAdb.validateEndpoint(it)}.isFailure)}
    }
    @Test fun phoneCapabilityCatalogMapsEveryAdvertisedActionAndRejectsUnknownArguments()=runBlocking {
        val registry=com.jarves.mh.capabilities.CapabilityRegistry()
        PhoneCapabilities.install(registry,context)
        val names=registry.tools().let {rows->(0 until rows.length()).map {rows.getJSONObject(it).getString("name")}.toSet()}
        assertEquals(PhoneCapabilities.operations.toSet()+"phone.status",names)
        val rejected=registry.invoke("phone.call",JSONObject().put("number","+15551234567").put("bypass",true))
        assertFalse(rejected.getBoolean("ok"));assertEquals("INVALID_INPUT",rejected.getJSONObject("error").getString("code"))
        assertNull(shadowOf(context).nextStartedActivity)
    }

}
