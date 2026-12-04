package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class TerminalOutputSearchTest {
    @Test fun blankFilterKeepsEveryCommand() { assertTrue(terminalOutputMatches("", "", "  ")) }
    @Test fun findsCommandAndVisibleOutputIgnoringCase() {
        assertTrue(terminalOutputMatches("git status", "", "STATUS"))
        assertTrue(terminalOutputMatches("build", "\u001b[31mFAILED\u001b[0m", " failed "))
        assertFalse(terminalOutputMatches("build", "success", "failed"))
    }
    @Test fun treatsSearchAsLiteralText() {
        assertTrue(terminalOutputMatches("echo [x]", "", "[x]"))
        assertFalse(terminalOutputMatches("echo text", "", ".*"))
    }
}
