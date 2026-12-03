package com.jarves.mh.context

import com.jarves.mh.model.ChatMessage
import java.util.UUID

/**
 * One-tap compaction.
 *
 * Compaction never deletes the transcript. It hides the turns it summarised from what the agent is
 * sent, and keeps their full text on the record so the card in the chat can expand back to exactly
 * what was there. The summary is a local reduction (counts, the user's own requests, the work done),
 * not a model paraphrase, and it says so.
 */
data class CompactionRecord(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String,
    val atMillis: Long = System.currentTimeMillis(),
    val summarisedIds: List<String>,
    val summarisedCount: Int,
    val summary: String,
    val tokensBefore: Int,
    val tokensAfter: Int,
) {
    val savedTokens: Int get() = (tokensBefore - tokensAfter).coerceAtLeast(0)
}

data class CompactionPlan(
    val keep: List<ChatMessage>,
    val summarise: List<ChatMessage>,
    val summary: String,
)

object Compactor {
    /** Turns kept verbatim: enough for the agent to follow the immediate thread without the summary. */
    const val DEFAULT_KEEP_TURNS = 6
    const val MAX_QUOTED_REQUESTS = 5
    const val QUOTE_CHARS = 200

    fun plan(
        messages: List<ChatMessage>,
        keepTurns: Int = DEFAULT_KEEP_TURNS,
    ): CompactionPlan {
        val keepCount = keepTurns.coerceIn(1, 40)
        // The first user message is the objective of the chat. It is never summarised away, and the
        // most recent turns stay verbatim, so nothing an agent needs to continue is left to a summary.
        val firstUserIndex = messages.indexOfFirst { it.fromUser }
        val tailStart = (messages.size - keepCount).coerceAtLeast(0)
        val keep = LinkedHashSet<ChatMessage>()
        if (firstUserIndex >= 0) keep += messages[firstUserIndex]
        keep += messages.drop(tailStart)
        val keepIds = keep.map { it.id }.toSet()
        val summarise = messages.filterNot { it.id in keepIds }
        return CompactionPlan(
            keep = messages.filter { it.id in keepIds },
            summarise = summarise,
            summary = summaryText(summarise, messages.size),
        )
    }

    fun summaryText(summarised: List<ChatMessage>, totalMessages: Int): String {
        if (summarised.isEmpty()) return ""
        val requests = summarised.filter { it.fromUser }
            .map { it.text.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .takeLast(MAX_QUOTED_REQUESTS)
            .map { if (it.length > QUOTE_CHARS) it.take(QUOTE_CHARS).trimEnd() + "…" else it }
        val agentTurns = summarised.count { !it.fromUser }
        val edits = summarised.sumOf { message -> message.workItems.count { !it.isCommand } }
        val commands = summarised.sumOf { message -> message.workItems.count { it.isCommand } }
        return buildString {
            appendLine("[Compacted locally: ${summarised.size} of $totalMessages messages were replaced by this note. No model rewrote them.]")
            appendLine("Earlier requests in this chat, in the user's own words:")
            if (requests.isEmpty()) appendLine("- (none recorded)") else requests.forEach { appendLine("- $it") }
            appendLine("Work in the compacted turns: $agentTurns agent replies, $edits file edits, $commands commands.")
            appendLine("The full text is kept in this chat and can be expanded from the compaction card.")
        }.trimEnd()
    }

    /** The history an agent is actually sent: compacted turns removed, the summary placed first. */
    fun historyFor(messages: List<ChatMessage>, record: CompactionRecord?): List<ChatMessage> {
        if (record == null || record.summarisedIds.isEmpty()) return messages
        val ids = record.summarisedIds.toSet()
        val kept = messages.filterNot { it.id in ids }
        if (record.summary.isBlank()) return kept
        val summaryMessage = ChatMessage(fromUser = false, text = record.summary)
        return listOf(summaryMessage) + kept
    }

    fun record(
        chatId: String,
        messages: List<ChatMessage>,
        keepTurns: Int = DEFAULT_KEEP_TURNS,
    ): CompactionRecord? {
        val plan = plan(messages, keepTurns)
        if (plan.summarise.isEmpty()) return null
        val before = ContextBudget.estimateTokens(messages)
        val after = ContextBudget.estimateTokens(historyFor(messages, CompactionRecord(
            chatId = chatId,
            summarisedIds = plan.summarise.map { it.id },
            summarisedCount = plan.summarise.size,
            summary = plan.summary,
            tokensBefore = before,
            tokensAfter = 0,
        )))
        return CompactionRecord(
            chatId = chatId,
            summarisedIds = plan.summarise.map { it.id },
            summarisedCount = plan.summarise.size,
            summary = plan.summary,
            tokensBefore = before,
            tokensAfter = after,
        )
    }

    /** Two compactions in a row must not lose the earlier one: the new record covers the union. */
    fun merge(existing: CompactionRecord?, next: CompactionRecord): CompactionRecord =
        if (existing == null) next else next.copy(
            summarisedIds = (existing.summarisedIds + next.summarisedIds).distinct(),
            summarisedCount = (existing.summarisedIds + next.summarisedIds).distinct().size,
            summary = existing.summary + "\n\n" + next.summary,
            tokensBefore = existing.tokensBefore,
        )
}
