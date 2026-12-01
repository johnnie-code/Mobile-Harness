package com.jarves.mh.cloudpc

import com.jcraft.jsch.*
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Bounded raw-byte WebSocket proxy. It never opens a direct TCP connection to the machine. */
class PcSshTunnel(private val client: OkHttpClient,private val request: Request): Proxy {
    private val incoming=LinkedBlockingQueue<ByteArray>(16)
    private var current=ByteArray(0); private var offset=0
    private val closed=AtomicBoolean(false)
    private var socket: WebSocket?=null
    private val input=object: InputStream() {
        override fun read(): Int { val byte=ByteArray(1); return if(read(byte,0,1)<0) -1 else byte[0].toInt() and 255 }
        override fun read(bytes: ByteArray,start: Int,count: Int): Int {
            if(count==0) return 0
            while(offset==current.size) {
                if(closed.get() && incoming.isEmpty()) return -1
                current=incoming.poll(30,TimeUnit.SECONDS) ?: throw SocketTimeoutException("SSH tunnel read timed out")
                offset=0
                if(current.isEmpty() && closed.get()) return -1
            }
            val n=minOf(count,current.size-offset); current.copyInto(bytes,start,offset,offset+n); offset+=n; return n
        }
    }
    private val output=object: OutputStream() {
        override fun write(byte: Int) { write(byteArrayOf(byte.toByte())) }
        override fun write(bytes: ByteArray,start: Int,count: Int) {
            check(!closed.get()) { "SSH tunnel closed" }
            check(socket?.send(bytes.toByteString(start,count))==true) { "SSH tunnel could not send bytes" }
        }
    }
    override fun connect(factory: SocketFactory?,host: String?,port: Int,timeout: Int) {
        val ready=CountDownLatch(1); val failure=AtomicReference<String?>(null)
        socket=client.newWebSocket(request,object: WebSocketListener() {
            override fun onOpen(ws: WebSocket,response: Response) { ready.countDown() }
            override fun onMessage(ws: WebSocket,bytes: ByteString) {
                if(bytes.size>1048576 || !incoming.offer(bytes.toByteArray())) { failure.set("SSH tunnel receive limit exceeded"); close() }
            }
            override fun onMessage(ws: WebSocket,text: String) { failure.set("SSH tunnel requires binary frames"); close() }
            override fun onFailure(ws: WebSocket,t: Throwable,response: Response?) { failure.set("SSH tunnel unavailable (${response?.code ?: t.javaClass.simpleName})"); close(); ready.countDown() }
            override fun onClosing(ws: WebSocket,code: Int,reason: String) { close(); ready.countDown() }
            override fun onClosed(ws: WebSocket,code: Int,reason: String) { close(); ready.countDown() }
        })
        check(ready.await(if(timeout>0) timeout.toLong() else 15000,TimeUnit.MILLISECONDS)) { close(); "SSH tunnel connection timed out" }
        failure.get()?.let { throw IllegalStateException(it) }
        check(!closed.get()) { "SSH tunnel closed during connection" }
    }
    override fun getInputStream(): InputStream=input
    override fun getOutputStream(): OutputStream=output
    override fun getSocket(): Socket?=null
    override fun close() { if(closed.compareAndSet(false,true)) { socket?.close(1000,"detach ssh"); incoming.offer(ByteArray(0)) } }
}

internal data class PcSshIdentity(val privateKey: ByteArray,val publicKey: String) {
    fun encoded(): String {
        val json=org.json.JSONObject().put("private",android.util.Base64.encodeToString(privateKey,android.util.Base64.NO_WRAP)).put("public",publicKey)
        return android.util.Base64.encodeToString(json.toString().toByteArray(),android.util.Base64.NO_WRAP)
    }
    companion object {
        fun generate(): PcSshIdentity {
            val pair=KeyPair.genKeyPair(JSch(),KeyPair.RSA,3072)
            try {
                val private=java.io.ByteArrayOutputStream(); val public=java.io.ByteArrayOutputStream()
                pair.writePrivateKey(private); pair.writePublicKey(public,"mobile-harness")
                return PcSshIdentity(private.toByteArray(),public.toString("UTF-8").trim())
            } finally { pair.dispose() }
        }
        fun decode(value: String): PcSshIdentity {
            val json=org.json.JSONObject(String(android.util.Base64.decode(value,android.util.Base64.DEFAULT),Charsets.UTF_8))
            return PcSshIdentity(android.util.Base64.decode(json.getString("private"),android.util.Base64.DEFAULT),json.getString("public"))
        }
    }
}

internal class PcHostKeys(private val load: ()->String?,private val save: (String)->Unit,private val approve: (String)->Boolean): HostKeyRepository {
    override fun check(host: String?,key: ByteArray): Int {
        val encoded=android.util.Base64.encodeToString(key,android.util.Base64.NO_WRAP)
        val old=load()
        if(old!=null) return if(java.security.MessageDigest.isEqual(old.toByteArray(),encoded.toByteArray())) HostKeyRepository.OK else HostKeyRepository.CHANGED
        if(!approve(fingerprint(key))) return HostKeyRepository.NOT_INCLUDED
        save(encoded); return HostKeyRepository.OK
    }
    override fun add(hostkey: HostKey?,userinfo: UserInfo?) = Unit
    override fun remove(host: String?,type: String?) = Unit
    override fun remove(host: String?,type: String?,key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID()="Cloud PC encrypted vault"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?,type: String?): Array<HostKey> = emptyArray()
    companion object {
        fun fingerprint(key: ByteArray)="SHA256:"+android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(key),android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }
}
