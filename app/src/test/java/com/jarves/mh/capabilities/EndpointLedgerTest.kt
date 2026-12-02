package com.jarves.mh.capabilities

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class EndpointLedgerTest {

    private fun registry(): CapabilityRegistry {
        val application = RuntimeEnvironment.getApplication()
        AppCapabilities::class.java.getDeclaredField("registry").apply { isAccessible = true; set(null, null) }
        return AppCapabilities.get(application)
    }

    @Test fun `every registered operation appears exactly once`() {
        val registry = registry()
        val ledger = EndpointLedger.build(registry, emptyList())
        val endpoints = ledger.getJSONArray("endpoints")
        val names = (0 until endpoints.length()).map { endpoints.getJSONObject(it).getString("name") }
        assertEquals(registry.names().size, names.size)
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.containsAll(registry.names()))
    }

    @Test fun `the ledger says where each operation reaches`() {
        assertEquals(EndpointLedger.Reach.MACHINE, EndpointLedger.reachOf("cloudpc_exec"))
        assertEquals(EndpointLedger.Reach.DEVICE, EndpointLedger.reachOf("device.call"))
        assertEquals(EndpointLedger.Reach.DEVICE, EndpointLedger.reachOf("channels.send"))
        assertEquals(EndpointLedger.Reach.LOOPBACK, EndpointLedger.reachOf("browser.open"))
        assertEquals(EndpointLedger.Reach.APP, EndpointLedger.reachOf("nex.projects.list"))
    }

    @Test fun `only app scoped operations claim full parity`() {
        val ledger = EndpointLedger.build(registry(), emptyList())
        val endpoints = ledger.getJSONArray("endpoints")
        for (i in 0 until endpoints.length()) {
            val endpoint = endpoints.getJSONObject(i)
            val expected = if (endpoint.getString("reach") == "app") "full" else "limited"
            assertEquals(endpoint.getString("name"), expected, endpoint.getString("parity"))
        }
    }

    @Test fun `reachability is stated honestly rather than implied`() {
        val ledger = EndpointLedger.build(registry(), emptyList())
        assertTrue(ledger.getString("bind").contains("127.0.0.1"))
        val reach = ledger.getJSONObject("reachability")
        assertTrue(reach.getString("fromAnotherMachine").contains("adb forward"))
        assertTrue(reach.getString("overTheNetwork").contains("not exposed"))
        assertTrue(reach.getString("cloudPc").contains("bridge"))
    }

    @Test fun `android limits are listed, not glossed over`() {
        val ledger = EndpointLedger.build(registry(), emptyList())
        val limits = ledger.getJSONArray("limits")
        val text = (0 until limits.length()).joinToString(" ") { limits.getString(it) }
        assertTrue(text.contains("CALL_PHONE"))
        assertTrue(text.contains("Accessibility"))
        assertTrue(text.contains("Notification"))
        assertTrue(text.contains("shared machine"))
    }

    @Test fun `key counts match the keys handed in`() {
        val keys = listOf(
            KeyRecord("1", "Laptop", "mhk_aaa", 1L, null, null),
            KeyRecord("2", "Old phone", "mhk_bbb", 1L, null, 9L),
        )
        val ledger = EndpointLedger.build(registry(), keys)
        assertEquals(1, ledger.getJSONObject("keys").getInt("active"))
        assertEquals(1, ledger.getJSONObject("keys").getInt("revoked"))
    }

    @Test fun `counts add up to the endpoint list`() {
        val ledger = EndpointLedger.build(registry(), emptyList())
        val counts = ledger.getJSONObject("counts")
        val total = counts.keys().asSequence().sumOf { counts.getInt(it) }
        assertEquals(ledger.getJSONArray("endpoints").length(), total)
    }

    @Test fun `cloud pc operations are machine reach, never full parity`() {
        val machine = EndpointLedger.Reach.MACHINE
        assertEquals(machine, EndpointLedger.reachOf("cloud.deploy"))
        assertEquals(machine, EndpointLedger.reachOf("cloud.list"))
        assertEquals(machine, EndpointLedger.reachOf("cloudpc_exec"))
        assertTrue(machine.id != EndpointLedger.Reach.APP.id)
    }
}
