package com.jarves.mh.phone

/** A session is an authenticated process lease, never an agent-supplied parameter. */
internal data class PhoneActor(val agent: String, val session: String?)
internal enum class PhoneDecision { ONCE, SESSION, ALWAYS, DENY }
internal class PhoneGrantPolicy(
    private val persistent: (String,String)->Boolean,
    private val savePersistent: (String,String,Boolean)->Unit,
) {
    private val sessions=mutableSetOf<Triple<String,String,String>>()
    @Synchronized fun allowed(actor: PhoneActor, operation: String): Boolean =
        persistent(actor.agent,operation) || actor.session?.let {Triple(actor.agent,it,operation) in sessions}==true
    @Synchronized fun remember(actor: PhoneActor,operation: String,decision: PhoneDecision) {
        when(decision) {
            PhoneDecision.SESSION -> sessions.add(Triple(actor.agent,requireNotNull(actor.session) {"This connection has no authenticated runtime session."},operation))
            PhoneDecision.ALWAYS -> savePersistent(actor.agent,operation,true)
            PhoneDecision.ONCE,PhoneDecision.DENY -> Unit
        }
    }
    @Synchronized fun sessionGrants()=sessions.toList()
    @Synchronized fun endSession(session: String) {sessions.removeAll {it.second==session}}
    @Synchronized fun revoke(agent: String,operation: String) {
        savePersistent(agent,operation,false)
        sessions.removeAll {it.first==agent && it.third==operation}
    }
}
