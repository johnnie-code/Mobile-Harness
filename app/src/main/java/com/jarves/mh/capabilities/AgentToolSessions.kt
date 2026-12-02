package com.jarves.mh.capabilities

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/** Process-bound credentials. Never persisted and never accepted after lease closure. */
internal object AgentToolSessions {
    data class Lease(val agent: String,val id: String,val token: String,val rootDigest: String)
    private val leases=mutableMapOf<String,Lease>()
    @Synchronized fun open(agent: String,rootSecret: String): Lease {
        val bytes=ByteArray(32).also {SecureRandom().nextBytes(it)}
        return Lease(agent,UUID.randomUUID().toString(),bytes.joinToString("") {"%02x".format(it)},digest(rootSecret)).also {leases[it.id]=it}
    }
    @Synchronized fun resolve(header: String?,rootSecret: String): Lease? {
        if(header==null)return null
        return leases.values.firstOrNull {it.rootDigest==digest(rootSecret) && MessageDigest.isEqual(header.toByteArray(),("Bearer "+it.token).toByteArray())}
    }
    @Synchronized fun active(id: String,rootSecret: String)=leases[id]?.rootDigest==digest(rootSecret)
    private fun digest(secret: String)=MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).joinToString("") {"%02x".format(it)}
    @Synchronized fun close(lease: Lease) {leases.remove(lease.id);com.jarves.mh.phone.PhoneControlGate.sessionClosed(lease.id)}
}
