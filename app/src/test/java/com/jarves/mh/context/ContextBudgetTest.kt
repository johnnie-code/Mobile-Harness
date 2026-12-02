package com.jarves.mh.context

import com.jarves.mh.model.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBudgetTest {
    private fun msg(text: String, user: Boolean = false) = ChatMessage(fromUser = user, text = text)

    @Test fun `empty text costs nothing`() {
        assertEquals(0, ContextBudget.estimateTokens(""))
    }

    @Test fun `estimation scales with the real transcript`() {
        val short = ContextBudget.estimateTokens("hello world")
        val long = ContextBudget.estimateTokens("hello world ".repeat(100))
        assertTrue(short in 1..4)
        assertTrue(long > short * 50)
    }

    @Test fun `each message carries a small envelope`() {
        val one = ContextBudget.estimateTokens(listOf(msg("aaaa")))
        val two = ContextBudget.estimateTokens(listOf(msg("aaaa"), msg("aaaa")))
        assertTrue(two > one)
        assertTrue(two - one <= ContextBudget.MESSAGE_OVERHEAD + 2)
    }

    @Test fun `a reported window is used and the number is marked measured`() {
        val usage = ContextBudget.usage(listOf(msg("x".repeat(400))), measuredTokens = 100, windowTokens = 200_000)
        assertEquals(100, usage.usedTokens)
        assertTrue(usage.measured)
        assertEquals(UsageBasis.WINDOW, usage.basis)
        assertEquals(1, usage.percent)
        assertTrue(usage.numberLabel.startsWith("100 tokens"))
    }

    @Test fun `without a window the percentage is against the budget and says so`() {
        val usage = ContextBudget.usage(listOf(msg("x".repeat(4000))), budgetTokens = 1_000)
        assertNull(usage.windowTokens)
        assertEquals(UsageBasis.BUDGET, usage.basis)
        assertTrue(usage.percentLabel.contains("compact budget"))
        assertTrue(usage.sourceLabel.contains("no window size"))
        assertTrue(usage.numberLabel.contains("estimated"))
    }

    @Test fun `bands sit exactly on 60 80 and 90`() {
        fun bandAt(percent: Int): UsageBand {
            val usage = ContextBudget.usage(emptyList(), budgetTokens = 10_000, measuredTokens = percent * 100)
            return usage.band
        }
        assertEquals(UsageBand.CALM, bandAt(59))
        assertEquals(UsageBand.NOTICE, bandAt(60))
        assertEquals(UsageBand.WARN, bandAt(80))
        assertEquals(UsageBand.CRITICAL, bandAt(90))
    }

    @Test fun `percent never exceeds one hundred`() {
        val usage = ContextBudget.usage(emptyList(), budgetTokens = 1_000, measuredTokens = 500_000)
        assertEquals(100, usage.percent)
    }

    @Test fun `a window of zero is treated as unknown rather than a divide by zero`() {
        val usage = ContextBudget.usage(emptyList(), measuredTokens = 10, windowTokens = 0)
        assertEquals(UsageBasis.BUDGET, usage.basis)
        assertTrue(usage.percent >= 0)
    }
}
