package com.jarves.mh.runtime

import kotlinx.coroutines.CancellationException

/** Bridges normally emit failures, but installer/service startup may throw before that happens. */
internal suspend fun launchAgentSession(start: suspend () -> Unit, failed: (Exception) -> Unit) {
    try { start() }
    catch(e: CancellationException) { throw e }
    catch(e: Exception) { failed(e) }
}

/** Saving one adapter's credential must never modify another adapter or provider account. */
internal fun savePhoneAgentCredential(id: String, secret: String, write: (String,String)->Unit, read: (String)->String?) {
    require(id.isNotBlank() && secret.isNotBlank())
    val slot="phone-agent:$id"
    write(slot,secret.trim())
    check(read(slot)==secret.trim()) {"Could not save credential"}
}

/** Instruction/history/configuration preparation must also terminate a started turn on failure. */
internal fun prepareAgentSession(prepare: ()->Unit, failed: (Exception)->Unit) {
    try { prepare() }
    catch(e: CancellationException) { throw e }
    catch(e: Exception) { failed(e) }
}
