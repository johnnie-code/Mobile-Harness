package com.jarves.mh.runtime

import org.junit.Assert.*
import org.junit.Test

class AntigravityOAuthStateTest {
    @Test fun networkFailureDoesNotProveNewSignIn() {
        assertEquals(AntigravitySignInCheck.UNKNOWN,antigravitySignInCheck("network unavailable",1))
    }
}
