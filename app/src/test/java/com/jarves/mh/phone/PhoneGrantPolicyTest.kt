package com.jarves.mh.phone
import org.junit.Test
import org.junit.Assert.*
class PhoneGrantPolicyTest {
    private val saved=mutableSetOf<Pair<String,String>>()
    private fun policy()=PhoneGrantPolicy({a,o->a to o in saved},{a,o,v->if(v)saved.add(a to o) else saved.remove(a to o);Unit})
    @Test fun onceAndDenyNeverBecomeRememberedGrants() {
        val p=policy();val actor=PhoneActor("mimo","one")
        p.remember(actor,"phone.call",PhoneDecision.ONCE);assertFalse(p.allowed(actor,"phone.call"))
        p.remember(actor,"phone.call",PhoneDecision.DENY);assertFalse(p.allowed(actor,"phone.call"));assertTrue(saved.isEmpty())
    }
    @Test fun sessionNeverCrossesAgentOperationOrSiblingProcess() {
        val p=policy();val actor=PhoneActor("mimo","one")
        p.remember(actor,"phone.call",PhoneDecision.SESSION);assertTrue(p.allowed(actor,"phone.call"))
        assertFalse(p.allowed(PhoneActor("mimo","two"),"phone.call"));assertFalse(p.allowed(PhoneActor("claude","one"),"phone.call"));assertFalse(p.allowed(actor,"phone.sms.send"))
        p.endSession("one");assertFalse(p.allowed(actor,"phone.call"))
    }
    @Test fun alwaysPersistsButRevokeRemovesBothKindsOfGrant() {
        val p=policy();val actor=PhoneActor("mimo","one")
        p.remember(actor,"phone.call",PhoneDecision.SESSION);p.remember(actor,"phone.call",PhoneDecision.ALWAYS)
        assertTrue(policy().allowed(PhoneActor("mimo","new"),"phone.call"))
        p.revoke("mimo","phone.call");assertFalse(p.allowed(actor,"phone.call"));assertTrue(saved.isEmpty())
    }
    @Test(expected=IllegalArgumentException::class) fun sessionRequiresAuthenticatedIdentity() {policy().remember(PhoneActor("mimo",null),"phone.call",PhoneDecision.SESSION)}
}
