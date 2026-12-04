package com.jarves.mh.context

import com.jarves.mh.model.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactorTest {
    private fun chat(turns: Int): List<ChatMessage> = (1..turns).mapIndexed { index, _ ->
        ChatMessage(fromUser = index % 2 == 0, text = "turn ${index + 1} " + "x".repeat(400))
    }

    @Test fun `the first user request is never summarised away`() {
        val messages = chat(20)
        val plan = Compactor.plan(messages, keepTurns = 4)
        val firstUser = messages.first { it.fromUser }
        assertTrue(plan.keep.any { it.id == firstUser.id })
        assertTrue(plan.summarise.none { it.id == firstUser.id })
    }

    @Test fun `the most recent turns stay verbatim`() {
        val messages = chat(20)
        val plan = Compactor.plan(messages, keepTurns = 6)
        val tail = messages.takeLast(6).map { it.id }
        assertTrue(plan.keep.map { it.id }.containsAll(tail))
    }

    @Test fun `keep and summarise together are the whole transcript, with nothing lost or duplicated`() {
        val messages = chat(15)
        val plan = Compactor.plan(messages, keepTurns = 5)
        val ids = (plan.keep + plan.summarise).map { it.id }
        assertEquals(messages.size, ids.size)
        assertEquals(messages.map { it.id }.toSet(), ids.toSet())
    }

    @Test fun `the summary says it was local and counts what it covered`() {
        val messages = chat(12)
        val plan = Compactor.plan(messages, keepTurns = 4)
        assertTrue(plan.summary.contains("Compacted locally"))
        assertTrue(plan.summary.contains("${plan.summarise.size} of ${messages.size} messages"))
        assertTrue(plan.summary.contains("in the user's own words"))
    }

    @Test fun `the summary quotes the user rather than paraphrasing`() {
        // The first request is kept verbatim by design, so the quotable one sits in the middle where it
        // really does get summarised. A summary that paraphrased would lose these exact words.
        val messages = listOf(
            ChatMessage(fromUser = true, text = "Start a settings screen"),
            ChatMessage(fromUser = false, text = "Started"),
            ChatMessage(fromUser = true, text = "Add a dark mode toggle to settings"),
            ChatMessage(fromUser = false, text = "Added"),
        ) + chat(10)
        val plan = Compactor.plan(messages, keepTurns = 2)
        assertTrue(plan.summarise.any { it.text == "Add a dark mode toggle to settings" })
        assertTrue(plan.summary.contains("Add a dark mode toggle to settings"))
    }

    @Test fun `history drops the summarised turns and leads with the summary`() {
        val messages = chat(10)
        val record = Compactor.record("chat-1", messages, keepTurns = 4)!!
        val history = Compactor.historyFor(messages, record)
        assertTrue(history.first().text.contains("Compacted locally"))
        val ids = history.drop(1).map { it.id }
        assertTrue(ids.none { it in record.summarisedIds })
        assertEquals(messages.size - record.summarisedCount + 1, history.size)
    }

    @Test fun `no record means the transcript is sent untouched`() {
        val messages = chat(6)
        assertNull(Compactor.record("chat-1", messages, keepTurns = 20))
        assertEquals(messages, Compactor.historyFor(messages, null))
    }

    @Test fun `a record reports the tokens it saved`() {
        val messages = chat(30)
        val record = Compactor.record("chat-1", messages, keepTurns = 4)!!
        assertTrue(record.tokensBefore > record.tokensAfter)
        assertTrue(record.savedTokens > 0)
        assertEquals(record.summarisedCount, record.summarisedIds.size)
    }

    @Test fun `compacting twice keeps the earlier summary and covers the union`() {
        val messages = chat(20)
        val first = Compactor.record("chat-1", messages, keepTurns = 6)!!
        val second = Compactor.record("chat-1", messages, keepTurns = 2)!!
        val merged = Compactor.merge(first, second)
        assertTrue(merged.summary.contains(first.summary.split("\n").first()))
        assertEquals(merged.summarisedIds.distinct().size, merged.summarisedCount)
        assertTrue(merged.summarisedIds.containsAll(first.summarisedIds))
        assertTrue(merged.summarisedIds.containsAll(second.summarisedIds))
    }
}
