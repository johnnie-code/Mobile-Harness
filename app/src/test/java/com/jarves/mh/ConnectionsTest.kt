package com.jarves.mh

import com.jarves.mh.connections.*
import com.jarves.mh.data.VaultCipher
import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.json.JSONObject
import javax.crypto.KeyGenerator
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse

class ConnectionsTest {
    @get:Rule val temp=TemporaryFolder()
    private fun connection(id: String,model: String,enabled: Boolean=true)=Connection(id,id,"openai","https://example.com/v1",model,enabled=enabled)
    @Test fun routerHonorsSpeedAndPreferenceAndDisabled() {
        val pro=connection("pro","claude-sonnet-4-5"); val fast=connection("fast","gemini-flash"); val disabled=connection("disabled","mini",false)
        assertEquals("fast",ModelRouter.rank(listOf(pro,fast,disabled),RoutingPreference("speed")).first().connection.id)
        assertEquals("pro",ModelRouter.rank(listOf(pro,fast),RoutingPreference("speed","pro")).first().connection.id)
        assertEquals(2,ModelRouter.rank(listOf(pro,fast,disabled),RoutingPreference()).size)
        assertTrue(ModelRouter.rank(listOf(pro),RoutingPreference()).first().reason.contains("priority"))
    }
    @Test fun vaultCipherRoundTripTamperAndFreshIv() {
        val key=KeyGenerator.getInstance("AES").apply {init(256)}.generateKey()
        val first=VaultCipher.encrypt(key,"secret-token");val second=VaultCipher.encrypt(key,"secret-token")
        val disk=temp.newFile();disk.writeBytes(first.ciphertext)
        assertFalse(String(disk.readBytes()).contains("secret-token"))
        assertEquals("secret-token",VaultCipher.decrypt(key,VaultCipher.Envelope(first.iv,disk.readBytes())))
        assertFalse(first.iv.contentEquals(second.iv))
        first.ciphertext[0]=(first.ciphertext[0].toInt() xor 1).toByte()
        assertTrue(runCatching {VaultCipher.decrypt(key,first)}.isFailure)
    }
    @Test fun connectionsPersistWithoutCredential() {
        val file=temp.newFile();file.delete();val store=ConnectionStore(file)
        store.save(connection("a","mini"));store.save(connection("b","sonnet"))
        assertEquals(2,ConnectionStore(file).list().size)
        store.save(store.list().first().copy(enabled=false,status="Disconnected"))
        assertFalse(ConnectionStore(file).list().first {it.id=="a"}.enabled)
        store.remove("b");assertEquals(1,store.list().size)
        assertFalse(file.readText().contains("secret"))
    }
    @Test fun schedulerSpecsAndHistorySurviveReopening() {
        val file=temp.newFile();file.delete();val records=WorkspaceRecords(file)
        val job=JobSpec("daily","./gradlew test",2,1440,"project-a","build")
        records.put("jobs",job.json()); records.put("job-history",JSONObject().put("id","run").put("status","failed"))
        val reopened=WorkspaceRecords(file)
        assertEquals(job,JobSpec.parse(reopened.rows("jobs").single()))
        assertEquals("failed",reopened.rows("job-history").single().getString("status"))
        assertTrue(runCatching {JobSpec("bad","task",0,1)}.isFailure)
    }
    @Test fun memoryScopeSearchAndReplacement() {
        val file=temp.newFile();file.delete();val records=WorkspaceRecords(file);val m=ProjectMemory(records)
        m.write("a","lessons","Use Gradle","same");m.write("b","decisions","Use Maven","b")
        assertEquals(1,m.search("a","gradle").size);assertTrue(m.search("b","gradle").isEmpty())
        m.write("a","lessons","Use Kotlin","same")
        assertFalse(m.context("a").contains("Maven"));assertFalse(m.context("a").contains("Gradle"))
        assertEquals(2,WorkspaceRecords(file).rows("memory").size)
    }
    @Test fun universalSearchFiltersAndDeduplicates() {
        val a=SearchDocument("1","tasks","a","Build","Gradle Kotlin")
        val b=SearchDocument("2","chats","b","Decision","Kotlin Compose")
        assertEquals(listOf(a),SessionSearch.find(listOf(a,a,b),"kotlin gradle"))
        assertEquals(listOf(b),SessionSearch.find(listOf(a,b),"KOTLIN","chats","b"))
        assertTrue(SessionSearch.find(listOf(a),"").isEmpty())
    }
    @Test fun webhookRoutingRequiresExactEnabledHook() {
        val c=Connection("hook","hook","webhook","http://127.0.0.1:8765")
        assertEquals(c,WebhookRouter.match("/hooks/hook",listOf(c)))
        assertNull(WebhookRouter.match("/hooks/hook?token=x",listOf(c)))
        assertNull(WebhookRouter.match("/hooks/hook",listOf(c.copy(enabled=false))))
        assertNull(WebhookRouter.match("/hooks/hook",listOf(c.copy(kind="openai"))))
    }
    @Test fun apiAuthRejectsMissingAndNearMatches() {
        assertFalse(ApiAuth.accepts(null,"secret"));assertFalse(ApiAuth.accepts("Bearer ",""))
        assertFalse(ApiAuth.accepts("Bearer secret2","secret"));assertFalse(ApiAuth.accepts("bearer secret","secret"))
        assertTrue(ApiAuth.accepts("Bearer secret","secret"))
    }
    @Test fun httpUsesSavedCredentialRejectsRedirectsAndSanitizesEchoes() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{\"echo\":\"test-secret\"}"))
            val c=connection("a","mini").copy(endpoint=server.url("/v1").toString())
            val http=IntegrationClient {"test-secret"}
            assertEquals("[redacted]",http.request(c,"/models").getString("echo"))
            val request=server.takeRequest();assertEquals("Bearer test-secret",request.getHeader("Authorization"));assertEquals("/v1/models",request.path)
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","https://example.org"))
            assertTrue(runCatching {http.request(c)}.exceptionOrNull() is IntegrationFailure)
        }
    }
    @Test fun mcpCarriesSessionIdAndParsesSseResponse() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Mcp-Session-Id","session-1").setBody("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}"))
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(MockResponse().setHeader("Content-Type","text/event-stream").setBody("event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[]}}\n\n"))
            val c=Connection("mcp","mcp","mcp",server.url("/mcp").toString())
            assertEquals(0,McpClient(IntegrationClient {null}).tools(c).getJSONArray("tools").length())
            server.takeRequest();assertEquals("session-1",server.takeRequest().getHeader("Mcp-Session-Id"));assertEquals("session-1",server.takeRequest().getHeader("Mcp-Session-Id"))
        }
    }
    @Test fun providerFallbackCallsNextProviderAfterFailure() {
        MockWebServer().use { first -> MockWebServer().use { second ->
            first.enqueue(MockResponse().setResponseCode(503))
            second.enqueue(MockResponse().setBody("{\"choices\":[{\"message\":{\"content\":\"fallback worked\"}}]}"))
            val file=temp.newFile();file.delete();val store=ConnectionStore(file)
            store.save(connection("1","mini").copy(endpoint=first.url("/v1").toString()))
            store.save(connection("2","mini").copy(endpoint=second.url("/v1").toString()))
            val reply=RoutedGateway(store,ProviderGateway(IntegrationClient {null})).complete("hello")
            assertEquals("fallback worked",reply.first);assertTrue(reply.second.contains("Failed earlier: 1"))
        } }
    }
}
