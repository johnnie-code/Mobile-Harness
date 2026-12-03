package com.jarves.mh.runtime

import org.junit.Assert.*
import org.junit.Test

class AntigravityOAuthStateTest {
    @Test fun codeCanOnlyBeSubmittedInCodeStepAndCannotInjectTerminalInput() {
        AntigravityAuthStatus.entries.filter {it!=AntigravityAuthStatus.AWAITING_CODE}.forEach {status ->
            assertThrows(IllegalStateException::class.java) {validatedAntigravityCode("code",status)}
        }
        listOf("", "abc\n/quit", "abc\u001b[31m", "code with spaces").forEach {code ->
            assertThrows(IllegalArgumentException::class.java) {validatedAntigravityCode(code,AntigravityAuthStatus.AWAITING_CODE)}
        }
        assertEquals("4/code-123",validatedAntigravityCode(" 4/code-123 ",AntigravityAuthStatus.AWAITING_CODE))
    }
    @Test fun rejectedExpiredCancelledAndNetworkExchangeFailuresHaveRecovery() {
        assertTrue(antigravityOAuthError("invalid_grant")!!.contains("expired"))
        assertTrue(antigravityOAuthError("access_denied")!!.contains("cancelled"))
        assertTrue(antigravityOAuthError("failed to exchange")!!.contains("connection"))
        assertNull(antigravityOAuthError("Waiting for code"))
    }
    @Test fun networkFailureDoesNotProveNewSignInAndOnlyGoogleUrlsAreOpened() {
        assertEquals(AntigravitySignInCheck.UNKNOWN,antigravitySignInCheck("network unavailable",1))
        assertNull(extractGoogleOAuthUrl("Open browser https://evil.example/code"))
        assertNull(extractGoogleOAuthUrl("Open https://accounts.google.com.evil.example/authorize"))
    }
}
