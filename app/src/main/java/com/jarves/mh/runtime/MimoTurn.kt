package com.jarves.mh.runtime

import com.jarves.mh.model.RuntimeEvent
import kotlinx.coroutines.*
import org.json.JSONObject

internal interface MimoTurnTransport {
    fun prompt(session: String, text: String, model: MimoModel)
    fun events(consume: (JSONObject) -> Boolean)
    fun cancel()
}

/** Subscribe first; only an observed busy → idle transition can complete a turn. */
internal class MimoTurn(private val transport: MimoTurnTransport) {
    suspend fun run(remote: String, local: String, prompt: String, model: MimoModel,
        stopped: () -> Boolean, emit: suspend (RuntimeEvent) -> Unit) = coroutineScope {
        val decoder = MimoEventDecoder(remote, local)
        val connected = CompletableDeferred<Unit>()
        val stream = async(Dispatchers.IO) {
            transport.events { event ->
                if (event.optString("type") == "server.connected") connected.complete(Unit)
                decoder.decode(event).forEach { mapped -> runBlocking { emit(mapped) } }
                !stopped() && !decoder.idle && decoder.failure == null
            }
        }
        try {
            try { withTimeout(15_000) { connected.await() } }
            catch (e: TimeoutCancellationException) { error("MiMo Code did not open its event stream. Retry the turn.") }
            check(!stopped()) { "Stopped by user" }
            transport.prompt(remote, prompt, model)
            stream.await()
            check(!stopped() && decoder.idle && decoder.failure == null) {
                decoder.failure ?: if (stopped()) "Stopped by user" else "The connection to MiMo Code was lost. Retry from Chat."
            }
        } finally { transport.cancel(); stream.cancel() }
    }
}
