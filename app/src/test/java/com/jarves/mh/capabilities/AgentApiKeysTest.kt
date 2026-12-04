package com.jarves.mh.capabilities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The key rules are pure, so they are exercised without an Android runtime. */
class AgentApiKeysTest {

    private class Memory(private var value: String? = null) : KeyStorage {
        var writes = 0
        override fun read(): String? = value
        override fun write(value: String) { this.value = value; writes++ }
        fun raw(): String = value.orEmpty()
    }

    private fun store(storage: KeyStorage = Memory(), clock: () -> Long = { 1_000L }) =
        AgentApiKeyStore(storage, clock, random = { n -> ByteArray(n) { 7 } })

    @Test fun `a new key is prefixed and long enough to be unguessable`() {
        val issued = store().create("Laptop")
        assertTrue(issued.secret.startsWith(AgentApiKeyStore.PREFIX))
        assertTrue(issued.secret.length >= 40)
        assertEquals("Laptop", issued.label)
    }

    @Test fun `the secret is never stored, only its hash and a short prefix`() {
        val memory = Memory()
        val issued = store(memory).create("Laptop")
        assertFalse(memory.raw().contains(issued.secret))
        assertTrue(memory.raw().contains(issued.prefix))
        assertTrue(memory.raw().contains(AgentApiKeyStore.hash(issued.secret)))
    }

    @Test fun `listing shows the prefix and never the secret`() {
        val memory = Memory()
        val issued = store(memory).create("Laptop")
        val record = store(memory).list().single()
        assertEquals(issued.prefix, record.prefix)
        assertFalse(record.toString().contains(issued.secret))
        assertFalse(record.revoked)
    }

    @Test fun `the issued key authenticates`() {
        val store = store()
        val issued = store.create("Laptop")
        val check = store.verify("Bearer ${issued.secret}")
        assertEquals(AuthOutcome.OK, check.outcome)
        assertEquals(issued.id, check.keyId)
    }

    @Test fun `a missing header is its own failure`() {
        val check = store().verify(null)
        assertEquals(AuthOutcome.MISSING, check.outcome)
        assertEquals(401, check.outcome.status)
        assertEquals("AUTH_MISSING_KEY", check.outcome.code)
    }

    @Test fun `a non bearer header is malformed rather than unknown`() {
        assertEquals(AuthOutcome.MALFORMED, store().verify("Basic abc").outcome)
        assertEquals(AuthOutcome.MALFORMED, store().verify("Bearer ").outcome)
    }

    @Test fun `an unrelated key is unknown`() {
        val store = store()
        store.create("Laptop")
        val check = store.verify("Bearer mhk_notarealkey")
        assertEquals(AuthOutcome.UNKNOWN, check.outcome)
        assertEquals(401, check.outcome.status)
    }

    @Test fun `a revoked key reports 403 revoked, not unknown`() {
        val store = store()
        val issued = store.create("Old laptop")
        assertTrue(store.revoke(issued.id))
        val check = store.verify("Bearer ${issued.secret}")
        assertEquals(AuthOutcome.REVOKED, check.outcome)
        assertEquals(403, check.outcome.status)
        assertEquals("AUTH_KEY_REVOKED", check.outcome.code)
        assertTrue(store.list().single().revoked)
    }

    @Test fun `revoking twice is a no-op`() {
        val store = store()
        val issued = store.create("Old laptop")
        assertTrue(store.revoke(issued.id))
        assertFalse(store.revoke(issued.id))
        assertFalse(store.revoke("no-such-id"))
    }

    @Test fun `rotation keeps the id and label and kills the old secret`() {
        var clock = 1_000L
        val store = AgentApiKeyStore(Memory(), { clock }, random = { n -> ByteArray(n) { clock.toByte() } })
        val issued = store.create("Laptop")
        clock = 2_000L
        val rotated = store.rotate(issued.id)!!
        assertEquals(issued.id, rotated.id)
        assertEquals("Laptop", rotated.label)
        assertNotEquals(issued.secret, rotated.secret)
        assertEquals(AuthOutcome.UNKNOWN, store.verify("Bearer ${issued.secret}").outcome)
        assertEquals(AuthOutcome.OK, store.verify("Bearer ${rotated.secret}").outcome)
    }

    @Test fun `a revoked key cannot be rotated back to life`() {
        val store = store()
        val issued = store.create("Laptop")
        store.revoke(issued.id)
        assertNull(store.rotate(issued.id))
    }

    @Test fun `use is recorded so the app can show which key is live`() {
        var clock = 1_000L
        val store = AgentApiKeyStore(Memory(), { clock }, random = { n -> ByteArray(n) { 3 } })
        val issued = store.create("Laptop")
        assertNull(store.list().single().lastUsedAt)
        clock = 5_000L
        store.verify("Bearer ${issued.secret}")
        assertEquals(5_000L, store.list().single().lastUsedAt)
    }

    @Test fun `keys are capped so the list stays usable`() {
        val store = store()
        repeat(AgentApiKeyStore.MAX_KEYS) { store.create("Key $it") }
        val failure = runCatching { store.create("One too many") }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test fun `hashing is stable and comparison is exact`() {
        val issued = store().create("Laptop")
        assertEquals(AgentApiKeyStore.hash(issued.secret), AgentApiKeyStore.hash(issued.secret))
        assertTrue(AgentApiKeyStore.matches(issued.secret, AgentApiKeyStore.hash(issued.secret)))
        assertFalse(AgentApiKeyStore.matches(issued.secret + "x", AgentApiKeyStore.hash(issued.secret)))
    }
}
