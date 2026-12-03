package com.jarves.mh.network

import com.jarves.mh.model.ProviderProtocol
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SetupCatalogTest {
    @Test fun catalogKeepsOnlyReportedSpecificationsAndSearchesIdsAndNames() {
        val models=ModelResponseParser.parse("""{"data":[{"id":"vendor/small","name":"Friendly model","context_length":32768,"pricing":{"prompt":"0.000001","completion":"0.000003"},"architecture":{"input_modalities":["text","image"]}},{"id":"bare"}]}""")
        val rich=models.single {it.id=="vendor/small"}
        assertEquals("Friendly model",rich.displayName)
        assertEquals(32768L,rich.contextTokens)
        assertEquals(listOf("text","image"),rich.modalities)
        assertEquals("0.000001",rich.inputPrice)
        assertEquals("",models.single {it.id=="bare"}.details)
        assertEquals(listOf(rich),filterModels(models," friendly "))
        assertEquals(listOf(rich),filterModels(models,"VENDOR/"))
        assertTrue(filterModels(models,"missing").isEmpty())
    }
    @Test fun anthropicContextIsReadWhenReturned() {
        val model=ModelResponseParser.parse("""{"data":[{"id":"claude","display_name":"Claude","max_input_tokens":200000}]}""").single()
        assertEquals(200000L,model.contextTokens)
        assertNull(model.inputPrice)
    }
    @Test fun enteredCredentialIsUsedForDiscoveryAndTinyModelProbeAndRealErrorsArePreserved() = runBlocking {
        val server=ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1")).apply {soTimeout=15000}
        val worker=Executors.newSingleThreadExecutor()
        val seen=java.util.Collections.synchronizedList(mutableListOf<Pair<String,String>>())
        val served=worker.submit {
            repeat(3) { index -> server.accept().use { call ->
                call.soTimeout=15000
                val reader=call.getInputStream().bufferedReader()
                val request=reader.readLine().split(" ")
                val headers=mutableMapOf<String,String>()
                while(true) {
                    val line=reader.readLine() ?: break
                    if(line.isEmpty()) break
                    headers[line.substringBefore(":").lowercase()]=line.substringAfter(":").trim()
                }
                seen += headers["authorization"].orEmpty() to request[1]
                val input=CharArray(headers["content-length"]?.toInt() ?: 0)
                var offset=0
                while(offset<input.size) {val count=reader.read(input,offset,input.size-offset);check(count>0);offset+=count}
                if(index==1) check(String(input).contains("my-model"))
                val body=when(index) {0 -> """{"data":[{"id":"my-model"}]}"""; 1 -> """{"error":{"message":"This account cannot use my-model: entered-key"}}"""; else -> """{"data":[]}"""}
                val status=if(index==1) "403 Forbidden" else "200 OK"
                call.getOutputStream().write(("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n"+body).toByteArray())
            } }
        }
        try {
            val client=ProviderApiClient()
            val url="http://127.0.0.1:${server.localPort}/v1"
            assertTrue(client.discoverModels(url,"entered-key",ProviderProtocol.OPENAI_CHAT) is ModelDiscoveryResult.Success)
            val result=client.validate(url,"my-model","entered-key",ProviderProtocol.OPENAI_CHAT,emptyList()) as ConnectionValidation.Failure
            assertEquals("This account cannot use my-model: [redacted]",result.providerMessage)
            val empty=client.discoverModels(url,"second-key",ProviderProtocol.OPENAI_CHAT) as ModelDiscoveryResult.Success
            assertTrue(empty.models.isEmpty())
            served.get(20,TimeUnit.SECONDS)
            assertEquals(listOf("Bearer entered-key" to "/v1/models","Bearer entered-key" to "/v1/chat/completions", "Bearer second-key" to "/v1/models"),seen)
        } finally {server.close();worker.shutdownNow()}
    }
}
