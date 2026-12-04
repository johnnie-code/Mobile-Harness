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
    @Test fun failedReplyCanRetryOnlyTheCurrentRequest() {
        val q=RuntimeApprovalQueue();val first=request("one");q.offer(first)
        assertTrue(q.claim(first));q.retry(request("foreign"));assertFalse(q.claim(first))
        q.retry(first);assertTrue(q.claim(first));q.complete();q.retry(first);assertFalse(q.claim(first))
    }

    @Test fun expiredRequestsAdvanceTheCardWithoutRacingAReply() {
        val q=RuntimeApprovalQueue();val first=request("one");val second=request("two");val third=request("three")
        q.offer(first);q.offer(second);q.offer(third)
        val queued=q.expire(third)!!;assertFalse(queued.visible);assertNull(queued.next)
        q.claim(first);assertNull(q.expire(first));q.retry(first)
        val active=q.expire(first)!!;assertTrue(active.visible);assertEquals(second,active.next)
        assertTrue(q.claim(second));assertNull(q.expire(first));assertNull(q.complete())
    }

}
