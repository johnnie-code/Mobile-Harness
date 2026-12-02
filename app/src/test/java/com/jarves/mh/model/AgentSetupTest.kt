package com.jarves.mh.model

import org.junit.Assert.*
import org.junit.Test
import com.jarves.mh.runtime.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException

class AgentSetupTest {
    @Test fun everyCatalogEntryDeclaresItsRealPrerequisites() {
        PhoneAgents.all.forEach {agent ->
            val schema=agentSetupSchema(agent.id,agent.name,agent.description,agent.loginLabel,agent.requiresKey)
            assertEquals(agent.requiresKey,schema.fields.any {it.id=="secret" && it.required})
            if(agent.requiresKey) assertTrue(schema.status(emptyMap()).startsWith("Needs setup"))
        }
        AgentKind.entries.forEach {kind -> assertTrue(agentSetupSchema(kind.stableId,kind.title,kind.subtitle).errors(emptyMap()).isNotEmpty())}
    }
    @Test fun freeCodeNeedsNeitherCredentialNorModel() {
        val agent=PhoneClis.all.single {it.id=="free-code"}
        val schema=agentSetupSchema(agent.id,agent.name,agent.description,agent.loginLabel,agent.requiresKey)
        assertTrue(schema.fields.isEmpty())
        assertEquals("Ready",schema.status(emptyMap()))
        assertFalse(agent.environment("").keys.any {it.endsWith("API_KEY") || it.endsWith("TOKEN")})
        assertTrue(agent.command("hello").contains("hello"))
    }
    @Test fun customProviderAllowsKeylessServerButHostedProvidersRequireKeys() {
        listOf("claude-code","deepseek-harness","pocketforge").forEach {id ->
            val custom=agentSetupSchema(id,id,"",provider=ProviderKind.CUSTOM)
            val values=mapOf("provider" to "CUSTOM","url" to "http://127.0.0.1:8080","model" to "local-model","protocol" to "anthropic-messages")
            assertTrue(custom.errors(values).isEmpty())
            assertFalse(custom.fields.single {it.id=="secret"}.required)
            val hosted=agentSetupSchema(id,id,"",provider=ProviderKind.ANTHROPIC)
            assertEquals("API key or subscription token is required",hosted.errors(values+("provider" to "ANTHROPIC"))["secret"])
        }
    }
    @Test fun keyAloneNeverMakesAnInvalidProviderReady() {
        val schema=agentSetupSchema("deepseek-harness","DeepSeek","")
        val partial=mapOf("secret" to "saved-key")
        assertEquals(setOf("provider","url","model","protocol"),schema.errors(partial).keys)
        val valid=partial+mapOf("provider" to "DEEPSEEK","url" to "https://api.deepseek.com/anthropic","model" to "deepseek-v4-flash","protocol" to "anthropic-messages")
        assertEquals("Ready",schema.status(valid))
        assertTrue(schema.errors(valid+("url" to "not a URL")).containsKey("url"))
        assertTrue(schema.errors(valid+("provider" to "CLAUDE")).containsKey("provider"))
    }
    @Test fun subscriptionLoginDoesNotRequireAnUnusedUrl() {
        val schema=agentSetupSchema("claude-code","Claude","",provider=ProviderKind.CLAUDE)
        assertTrue(schema.errors(mapOf("provider" to "CLAUDE","secret" to "token","model" to "default")).isEmpty())
    }
    @Test fun credentialUpdateCannotBreakOtherAgentsOrAnthropicProvider() {
        val slots=mutableMapOf("ANTHROPIC" to "provider-original","phone-agent:pi" to "pi-original","phone-agent:mimo" to "mimo-original")
        savePhoneAgentCredential("pi","pi-new",{k,v->slots[k]=v},{slots[it]})
        assertEquals("pi-new",slots["phone-agent:pi"])
        assertEquals("provider-original",slots["ANTHROPIC"])
        assertEquals("mimo-original",slots["phone-agent:mimo"])
    }
    @Test fun failedCredentialWriteNeverReportsSaved() {
        assertThrows(IllegalStateException::class.java) {savePhoneAgentCredential("pi","new",{_,_->},{null})}
    }
    @Test fun migrationKeepsExistingKeysAndDoesNotReintroduceSharedFallback() {
        assertEquals("own",resolveAgentSecret("own","legacy",false))
        assertEquals("legacy",resolveAgentSecret(null,"legacy",false))
        assertNull(resolveAgentSecret(null,"changed-shared",true))
    }
    @Test fun thrownStartupFailureReleasesRunningStateForEveryAdapter() = runBlocking {
        (AgentKind.entries.map {it.stableId}+PhoneAgents.all.map {it.id}).forEach {agent ->
            var running=true
            var failure: String?=null
            launchAgentSession(start={throw IllegalStateException("$agent startup failed")},failed={failure=it.message;running=false})
            assertFalse(running);assertEquals("$agent startup failed",failure)
        }
    }
    @Test fun preparationFailureCannotStrandTheTurn() {
        var running=true
        prepareAgentSession({throw IllegalStateException("Stored instructions unreadable")},{running=false})
        assertFalse(running)
    }
    @Test fun cancellationIsNotConvertedIntoAStartupFailure() = runBlocking {
        try {launchAgentSession({throw CancellationException("cancel")},{fail("Cancellation must propagate")});fail("expected cancellation")}
        catch(expected: CancellationException) {assertEquals("cancel",expected.message)}
    }
    @Test fun chosenGuestModelReachesTheActualCommand() {
        listOf("pi","miii","opencode","kilo","clai","alphacode").forEach {id ->
            val cli=PhoneClis.all.first {it.id==id}
            assertTrue(cli.command("hello","my-model").any {it=="my-model" || it=="anthropic/my-model"})
        }
    }
}
