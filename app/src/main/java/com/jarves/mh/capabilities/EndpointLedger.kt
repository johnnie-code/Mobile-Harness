package com.jarves.mh.capabilities

import org.json.JSONArray
import org.json.JSONObject

/**
 * The endpoint ledger: what an outside agent can actually do, generated from the live registry so it can
 * never drift from the code. Every operation carries the honest answer about parity, because "full access"
 * is only true for the app's own controls.
 */
object EndpointLedger {

    /** How far an operation's effect reaches. */
    enum class Reach(val id: String, val note: String) {
        APP("app", "Acts on this app: projects, chats, files, skills, plugins, jobs"),
        MACHINE("cloud_pc", "Acts on the shared Cloud PC machine, not this phone"),
        DEVICE("device", "Acts on this phone and needs the Android runtime permission or service to be granted"),
        PROVIDER("provider_account", "Acts on a provider account and needs that account to be signed in"),
        LOOPBACK("loopback", "Only reachable from this device or through adb forward; not from the open network"),
    }

    private val rules = listOf(
        "cloudpc_" to Reach.MACHINE,
        "cloud." to Reach.MACHINE,
        "device." to Reach.DEVICE,
        "channels." to Reach.DEVICE,
        "browser." to Reach.LOOPBACK,
        "git." to Reach.PROVIDER,
        "router." to Reach.PROVIDER,
        "memory." to Reach.APP,
        "skills." to Reach.APP,
        "nex." to Reach.APP,
        "vault." to Reach.APP,
        "checkpoints." to Reach.APP,
        "activity." to Reach.APP,
        "connections." to Reach.PROVIDER,
        "jobs." to Reach.APP,
        "search." to Reach.APP,
        "worker." to Reach.APP,
    )

    fun reachOf(name: String): Reach =
        rules.firstOrNull { (prefix, _) -> name.startsWith(prefix) }?.second ?: Reach.APP

    fun build(registry: CapabilityRegistry, keys: List<KeyRecord>): JSONObject {
        val endpoints = JSONArray()
        registry.names().sorted().forEach { name ->
            val capability = registry.describe(name)
            val reach = reachOf(name)
            endpoints.put(
                JSONObject()
                    .put("name", name)
                    .put("description", capability?.description ?: "")
                    .put("reach", reach.id)
                    .put("reachNote", reach.note)
                    .put("parity", if (reach == Reach.APP) "full" else "limited"),
            )
        }
        val counts = JSONObject()
        Reach.entries.forEach { reach -> counts.put(reach.id, (0 until endpoints.length()).count { endpoints.getJSONObject(it).getString("reach") == reach.id }) }
        return JSONObject()
            .put("app", "kage")
            .put("package", "com.jarves.mh")
            .put("transport", "mcp-over-http")
            .put("path", "/mcp")
            .put("bind", "127.0.0.1:8765 (loopback)")
            .put("reachability", JSONObject()
                .put("fromThisDevice", "http://127.0.0.1:8765/mcp")
                .put("fromAnotherMachine", "adb forward tcp:8765 tcp:8765, then http://127.0.0.1:8765/mcp on that machine")
                .put("overTheNetwork", "not exposed; the app never binds a routable interface")
                .put("cloudPc", "the Cloud PC reaches the phone through the app's own bridge, not this port"))
            .put("limits", JSONArray()
                .put("Phone calls and SMS need CALL_PHONE and SEND_SMS granted at runtime; a denied permission is reported as a failure, never simulated.")
                .put("Screen taps and app launches need the Accessibility service enabled by hand in Android settings.")
                .put("Notification reading needs Notification access granted by hand.")
                .put("Provider, Git and Cloud PC operations act on an account that must already be signed in inside the app.")
                .put("Cloud PC operations run on a shared machine; they do not run on this phone.")
                .put("The app has no routable network listener, so an agent on another machine needs adb forward."))
            .put("keys", JSONObject()
                .put("active", keys.count { !it.revoked })
                .put("revoked", keys.count { it.revoked }))
            .put("counts", counts)
            .put("endpoints", endpoints)
    }
}
