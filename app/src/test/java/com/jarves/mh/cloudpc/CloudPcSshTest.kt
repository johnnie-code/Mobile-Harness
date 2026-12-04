package com.jarves.mh.cloudpc

import android.util.Base64
import com.jcraft.jsch.HostKeyRepository
import okhttp3.*
import okhttp3.mockwebserver.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class CloudPcSshTest {
    @Test fun tunnelCarriesRawSshBytesWithBearerAuth() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
                override fun onMessage(ws: WebSocket,bytes: ByteString) { ws.send(bytes) }
                override fun onClosing(ws: WebSocket,code: Int,reason: String) { ws.close(code,reason) }
            }))
            val api=CloudPcClient({server.url("/").toString()},{"session-bearer"})
            val tunnel=api.sshTunnel("ssh-durable")
            try {
                tunnel.connect(null,"not-a-dialable-host",22,5000)
                val bytes="SSH-2.0-client\r\n".toByteArray()
                tunnel.getOutputStream().write(bytes)
                val received=ByteArray(bytes.size); var count=0
                while(count<received.size) { val n=tunnel.getInputStream().read(received,count,received.size-count); assertTrue(n>0); count+=n }
                assertArrayEquals(bytes,received)
                val request=server.takeRequest(); assertEquals("/cloudpc/ssh?session=ssh-durable",request.path); assertEquals("Bearer session-bearer",request.getHeader("Authorization"))
            } finally {tunnel.close()}
        }
    }
    @Test fun realSshHandshakeAuthenticatesThroughMockWebSocketTunnel() {
        val sshd=org.apache.sshd.server.SshServer.setUpDefaultServer()
        sshd.host="127.0.0.1"; sshd.port=0
        val host=java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        sshd.keyPairProvider=org.apache.sshd.common.keyprovider.KeyPairProvider.wrap(host)
        sshd.publickeyAuthenticator=org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator { username,_,_ -> username=="cloudpc" }
        sshd.start()
        val identity=PcSshIdentity.generate()
        try { MockWebServer().use { server ->
            var tcp: java.net.Socket?=null
            server.enqueue(MockResponse().withWebSocketUpgrade(object: WebSocketListener() {
                override fun onOpen(ws: WebSocket,response: Response) {
                    val bridge=java.net.Socket("127.0.0.1",sshd.port); tcp=bridge
                    Thread {
                        try {
                            val bytes=ByteArray(8192); val input=bridge.getInputStream()
                            while(true) { val n=input.read(bytes); if(n<0) break; ws.send(bytes.toByteString(0,n)) }
                        } catch(_: java.io.IOException) { }
                    }.apply { isDaemon=true; start() }
                }
                override fun onMessage(ws: WebSocket,bytes: ByteString) { tcp!!.getOutputStream().write(bytes.toByteArray()); tcp!!.getOutputStream().flush() }
                override fun onClosing(ws: WebSocket,code: Int,reason: String) { tcp?.close(); ws.close(code,reason) }
            }))
            val api=CloudPcClient({server.url("/").toString()},{"session-token"})
            val client=com.jcraft.jsch.JSch()
            client.addIdentity("phone",identity.privateKey,null,null)
            var pinned: String?=null
            client.setHostKeyRepository(PcHostKeys({pinned},{pinned=it},{true}))
            val session=client.getSession("cloudpc","cloudpc-tunnel",22)
            session.setConfig("PreferredAuthentications","publickey"); session.setConfig("StrictHostKeyChecking","yes")
            session.setProxy(api.sshTunnel("ssh-handshake"))
            try { session.connect(15000); assertTrue(session.isConnected); assertNotNull(pinned) }
            finally {session.disconnect();client.removeAllIdentity();tcp?.close()}
        } } finally {identity.privateKey.fill(0);sshd.stop(true)}
    }
    @Test fun privateIdentityRoundTripsThroughWhitespaceFreeVaultEncoding() {
        val identity=PcSshIdentity.generate()
        try {
            assertTrue(identity.publicKey.startsWith("ssh-rsa "))
            val encoded=identity.encoded(); assertFalse(encoded.any { it.isWhitespace() })
            val restored=PcSshIdentity.decode(encoded)
            assertArrayEquals(identity.privateKey,restored.privateKey); assertEquals(identity.publicKey,restored.publicKey)
            assertFalse(identity.publicKey.contains("PRIVATE")); restored.privateKey.fill(0)
        } finally {identity.privateKey.fill(0)}
    }
    @Test fun firstHostKeyRequiresApprovalAndChangedKeysAreRejected() {
        var pin: String?=null; var prompts=0
        val keys=PcHostKeys({pin},{pin=it},{fingerprint -> prompts++; assertTrue(fingerprint.startsWith("SHA256:")); true})
        assertEquals(HostKeyRepository.OK,keys.check("tunnel",byteArrayOf(1,2,3)))
        assertEquals(HostKeyRepository.OK,keys.check("tunnel",byteArrayOf(1,2,3)))
        assertEquals(HostKeyRepository.CHANGED,keys.check("tunnel",byteArrayOf(3,2,1)))
        assertEquals(1,prompts)
        val rejected=PcHostKeys({null},{fail("Rejected key must not persist")},{false})
        assertEquals(HostKeyRepository.NOT_INCLUDED,rejected.check("tunnel",byteArrayOf(1)))
    }
    @Test fun onlyPublicKeyIsUploadedAndRevocationUsesKeyRoute() {
        MockWebServer().use { server ->
            val client=CloudPcClient({server.url("/").toString()},{"bearer"})
            server.enqueue(MockResponse().setBody("""{"id":"key-1"}"""))
            client.sshKeys("POST",JSONObject().put("name","phone").put("public_key","ssh-rsa PUBLIC"))
            val upload=server.takeRequest(); assertEquals("/cloudpc/ssh/keys",upload.path)
            val body=JSONObject(upload.body.readUtf8()); assertEquals(setOf("name","public_key"),body.keys().asSequence().toSet())
            server.enqueue(MockResponse().setBody("""{"keys":[]}""")); assertEquals(0,client.sshKeys().getJSONArray("keys").length()); server.takeRequest()
            server.enqueue(MockResponse().setBody("{}")); client.sshKeys("DELETE",id="key-1")
            val revoke=server.takeRequest(); assertEquals("DELETE",revoke.method); assertEquals("/cloudpc/ssh/keys/key-1",revoke.path)
        }
    }
}
