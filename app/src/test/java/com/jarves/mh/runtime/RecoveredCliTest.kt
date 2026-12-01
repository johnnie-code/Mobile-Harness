package com.jarves.mh.runtime

import com.jarves.mh.model.RuntimeEvent
import org.junit.Assert.*
import org.junit.Test

class RecoveredCliTest {
    @Test fun nativePayloadsBypassCrashingVendorWrappersAndKeepPromptLiteral() {
        listOf("opencode","kilo").forEach {id ->
            val cli=PhoneClis.all.single {it.id==id};val args=cli.command("hello; $(literal)")
            assertTrue(args.first().contains("cli-linux-arm64/bin/"));assertTrue("--format" in args);assertTrue("json" in args)
            assertEquals("hello; $(literal)",args.last())
        }
        assertTrue("--standalone" in PhoneClis.all.single {it.id=="opencode"}.command("hi"))
    }
    @Test fun fragmentedJsonTextAndBothVendorErrorShapesAreDecoded() {
        listOf("opencode","kilo").forEach {id ->
            val decoder=PhoneCliOutputDecoder(id,"session")
            assertTrue(decoder.feed("{\"type\":\"te").isEmpty())
            val delta=decoder.feed("xt\",\"part\":{\"text\":\"hello\"}}\n").single() as RuntimeEvent.AssistantDelta
            assertEquals("hello",delta.text)
            decoder.feed(if(id=="opencode") """{"type":"error","error":{"message":"invalid x-api-key","status":401}}""" else """{"type":"error","error":{"data":{"message":"invalid x-api-key"}}}""",final=true)
            assertEquals("invalid x-api-key",decoder.failure)
        }
    }
    @Test fun muslInstallersVerifyArchivesAndFreeCodeNeedsNoCredential() {
        listOf("kiro","alphacode","free-code").forEach {id ->
            val plan=PhoneClis.all.single {it.id==id}.installationCommand()
            assertTrue(plan.contains("musl"));assertTrue(plan.contains("sha256sum -c -"));assertFalse(plan.contains("curl -k"))
        }
        val free=PhoneClis.all.single {it.id=="free-code"}
        assertFalse(free.requiresKey);assertFalse(free.environment("secret").values.contains("secret"))
        assertTrue(free.command("hi").contains("-p"))
        assertEquals("secret",PhoneClis.all.single {it.id=="kiro"}.environment("secret")["KIRO_API_KEY"])
    }
}
