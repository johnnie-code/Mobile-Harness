package com.jarves.mh.runtime

import com.jarves.mh.model.ToolRequest
import org.junit.Assert.*
import org.junit.Test

class RuntimeApprovalQueueTest {
    private fun request(id: String, session: String="local") = ToolRequest(approvalId=id,sessionId=session,toolName="bash",explanation="git status",risk=com.jarves.mh.model.RiskLevel.HIGH)
    @Test fun parallelRequestsRemainAvailableAfterEachExplicitDecision() {
        val q=RuntimeApprovalQueue();val first=request("one");val second=request("two")
        assertEquals(first,q.offer(first));assertNull(q.offer(second))
        assertTrue(q.claim(first));assertFalse(q.claim(first))
        assertEquals(second,q.complete());assertTrue(q.claim(second));assertNull(q.complete())
    }
    @Test fun arrivalsDuringReplyDoNotReplaceTheVisibleCardOrAllowStaleReplies() {
        val q=RuntimeApprovalQueue();val first=request("one");val second=request("two")
        q.offer(first);assertTrue(q.claim(first));assertNull(q.offer(second));assertFalse(q.claim(second))
        assertEquals(second,q.complete());assertFalse(q.claim(first));assertFalse(q.claim(request("two","foreign")))
        assertTrue(q.claim(second))
    }
    @Test fun repeatedEventsAndStoppedSessionsDoNotLeaveDuplicateApprovals() {
        val q=RuntimeApprovalQueue();val first=request("one")
        q.offer(first);assertNull(q.offer(first));assertTrue(q.claim(first));assertNull(q.complete())
        q.offer(first);q.clear();assertFalse(q.claim(first));assertEquals(first,q.offer(first))
    }
}
