package com.jarves.mh.runtime

import com.jarves.mh.model.ToolRequest

/** Serializes concurrent vendor permission requests onto the existing single approval card. */
internal class RuntimeApprovalQueue {
    private val pending = ArrayDeque<ToolRequest>()
    private var active: ToolRequest? = null
    private var replying = false
    @Synchronized fun offer(request: ToolRequest): ToolRequest? {
        if (active?.approvalId == request.approvalId || pending.any { it.approvalId == request.approvalId }) return null
        if (active == null) { active = request; return request }
        pending.addLast(request)
        return null
    }
    @Synchronized fun claim(request: ToolRequest): Boolean {
        if (replying || active?.approvalId != request.approvalId || active?.sessionId != request.sessionId) return false
        replying = true
        return true
    }
    @Synchronized fun complete(): ToolRequest? {
        active = pending.removeFirstOrNull()
        replying = false
        return active
    }
    @Synchronized fun clear() { active = null; replying = false; pending.clear() }
}
