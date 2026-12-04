package com.jarves.mh.context

import com.jarves.mh.model.ChatMessage
import kotlin.math.ceil

/**
 * How much of a conversation is in the context window.
 *
 * Three honesty rules, because a context meter that invents numbers is worse than none:
 * 1. A measured count always wins. When a runtime reports usage we carry that number and say so.
 * 2. Without a measurement we estimate from the real transcript and label it "estimated".
 * 3. The window size is only known when the runtime or the profile states it. When it is unknown the
 *    percentage is taken against the user's compact budget instead, and [ContextUsage.basis] says so.
 *    We never present a budget as the model's window.
 */
enum class UsageBasis { WINDOW, BUDGET }

enum class UsageBand { CALM, NOTICE, WARN, CRITICAL }

data class ContextUsage(
    val usedTokens: Int,
    val windowTokens: Int?,
    val budgetTokens: Int,
    val basis: UsageBasis,
    val measured: Boolean,
    val source: String,
) {
    /** Null only when there is nothing to divide by, which cannot happen with a positive budget. */
    val percent: Int = run {
        val limit = (windowTokens ?: budgetTokens).coerceAtLeast(1)
        ceil(usedTokens * 100.0 / limit).toInt().coerceIn(0, 100)
    }

    val band: UsageBand = when {
        percent >= BAND_CRITICAL -> UsageBand.CRITICAL
        percent >= BAND_WARN -> UsageBand.WARN
        percent >= BAND_NOTICE -> UsageBand.NOTICE
        else -> UsageBand.CALM
    }

    /** "62% of the window" or "62% of your compact budget". Never a percentage without its basis. */
    val percentLabel: String =
        "$percent% of ${if (basis == UsageBasis.WINDOW) "the window" else "your compact budget"}"

    val numberLabel: String = if (measured) "$usedTokens tokens" else "~$usedTokens tokens (estimated)"

    val sourceLabel: String = when {
        measured -> "Measured by $source"
        basis == UsageBasis.WINDOW -> "Estimated from this chat; window reported by $source"
        else -> "Estimated from this chat; this agent reports no window size"
    }

    companion object {
        const val BAND_NOTICE = 60
        const val BAND_WARN = 80
        const val BAND_CRITICAL = 90
        const val DEFAULT_BUDGET = 120_000
    }
}

object ContextBudget {
    /** Roughly four characters to a token, plus a small per-message envelope for role and framing. */
    const val CHARS_PER_TOKEN = 4.0
    const val MESSAGE_OVERHEAD = 4

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return ceil(text.length / CHARS_PER_TOKEN).toInt()
    }

    fun estimateTokens(messages: List<ChatMessage>): Int =
        messages.sumOf { estimateTokens(it.text) + MESSAGE_OVERHEAD }

    /**
     * @param measuredTokens a count the runtime actually reported, or null when it reported nothing.
     * @param windowTokens the window the runtime or profile states, or null when it states nothing.
     */
    fun usage(
        messages: List<ChatMessage>,
        budgetTokens: Int = ContextUsage.DEFAULT_BUDGET,
        measuredTokens: Int? = null,
        windowTokens: Int? = null,
        source: String = "this chat",
    ): ContextUsage {
        val budget = budgetTokens.coerceAtLeast(1_000)
        val used = measuredTokens ?: estimateTokens(messages)
        return ContextUsage(
            usedTokens = used,
            windowTokens = windowTokens?.takeIf { it > 0 },
            budgetTokens = budget,
            basis = if (windowTokens != null && windowTokens > 0) UsageBasis.WINDOW else UsageBasis.BUDGET,
            measured = measuredTokens != null,
            source = source,
        )
    }
}
