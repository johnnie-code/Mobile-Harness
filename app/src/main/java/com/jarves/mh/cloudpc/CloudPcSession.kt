package com.jarves.mh.cloudpc

import kotlinx.coroutines.*
import org.json.JSONObject

/** Viewer lifecycle only. It never starts/stops a machine or cancels an agent job. */
internal suspend fun maintainPcSession(
    api: CloudPcApi, kind: String, session: String,
    receive: (JSONObject)->Unit, state: (String)->Unit, attached: (PcSocket)->Unit,
    initialBackoff: Long=1000L,
) = coroutineScope {
    var backoff=initialBackoff
    while(isActive) {
        val lost=CompletableDeferred<Boolean>()
        val socket=try {
            api.socket(kind,session,{ frame ->
                receive(frame)
                when(frame.optString("type")) {
                    "disconnected" -> lost.complete(frame.optBoolean("recoverable",true))
                    "exit" -> lost.complete(false)
                }
            },{ connection ->
                state(connection)
                if(connection.startsWith("Disconnected") || connection.startsWith("Invalid")) lost.complete(true)
            })
        } catch(e: CancellationException) { throw e }
        catch(e: Exception) {
            state("Disconnected: ${e.message.orEmpty()}")
            delay(backoff); backoff=(backoff*2).coerceAtMost(30000); continue
        }
        attached(socket)
        val ping=launch { if(kind=="desktop") while(isActive) { delay(15000); socket.send(JSONObject().put("type","ping")) } }
        val retry=try { lost.await() } finally {
            ping.cancel(); socket.send(JSONObject().put("type","detach")); socket.close()
        }
        if(!retry) break
        delay(backoff); backoff=(backoff*2).coerceAtMost(30000)
    }
}
