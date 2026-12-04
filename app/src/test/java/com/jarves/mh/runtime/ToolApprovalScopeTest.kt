package com.jarves.mh.runtime

import com.jarves.mh.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ToolApprovalScopeTest {
    @Test fun canonicalKeysIgnoreObjectOrderButPreserveEveryInputValueAndTool() {
        val a=JSONObject("""{"command":"git status","nested":{"a":1,"b":[true,"x"]}}""")
        val b=JSONObject("""{"nested":{"b":[true,"x"],"a":1},"command":"git status"}""")
        assertEquals(permissionInputKey("Bash",a),permissionInputKey("Bash",b))
        assertNotEquals(permissionInputKey("Bash",a),permissionInputKey("Read",b))
        b.put("command","git reset --hard")
        assertNotEquals(permissionInputKey("Bash",a),permissionInputKey("Bash",b))
    }
    @Test fun sessionGrantRequiresExplicitInputKeyAndCannotCrossRunOrChangedArguments() {
        val grants=SessionToolGrants()
        val one=ToolRequest(sessionId="one",toolName="Bash",explanation="Check",risk=RiskLevel.HIGH,sessionGrantKey="exact")
        assertFalse(grants.contains(one));grants.allow(one);assertTrue(grants.contains(one.copy(approvalId="next")))
        assertFalse(grants.contains(one.copy(sessionId="two")))
        assertFalse(grants.contains(one.copy(sessionGrantKey="changed")))
        assertFalse(grants.contains(one.copy(sessionGrantKey=null)))
        grants.clear();assertFalse(grants.contains(one))
        assertThrows(IllegalStateException::class.java) {grants.allow(one.copy(sessionGrantKey=null))}
    }
    @Test fun claudeRequestsCarryExactCommandAndCannotUseAnotherRunOrMalformedInput() {
        val json=JSONObject("""{"app_session":"current","tool_name":"Bash","tool_input":{"command":"git status","description":"Inspect changes"}}""")
        val parsed=claudePermissionRequest("id","current",json)
        assertEquals("git status",parsed.commandPreview);assertEquals("Inspect changes",parsed.explanation)
        assertNotNull(parsed.sessionGrantKey)
        assertThrows(IllegalArgumentException::class.java) {claudePermissionRequest("id","other",json)}
        json.put("tool_input","invalid")
        assertThrows(org.json.JSONException::class.java) {claudePermissionRequest("id","current",json)}
    }
}
