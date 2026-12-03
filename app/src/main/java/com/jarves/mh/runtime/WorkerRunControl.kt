package com.jarves.mh.runtime

/** Signals only the worker bound to this exact run. Failed signals never change the state. */
internal class WorkerRunControl {
    private var session: String? = null
    private var signal: ((Boolean) -> Unit)? = null
    private var paused = false

    @Synchronized fun bind(id: String, action: ((Boolean) -> Unit)?) {
        check(session == null) { "A worker is already attached." }
        session = id
        signal = action
        paused = false
    }
    @Synchronized fun setPaused(id: String, value: Boolean) {
        check(session == id) { "This worker is starting or has finished. Retry while the run is active." }
        val action = checkNotNull(signal) { "This agent cannot pause its local worker. Use Stop, then send a correction." }
        if (paused == value) return
        action(value)
        paused = value
    }
    @Synchronized fun clear(id: String) {
        if (session == id) { session = null; signal = null; paused = false }
    }
}
