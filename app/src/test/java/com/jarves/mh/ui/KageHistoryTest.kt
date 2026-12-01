package com.jarves.mh.ui

import com.jarves.mh.data.*
import com.jarves.mh.model.ProjectChat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class KageHistoryTest {
    @Test fun accountScopedDraftAndLastTargetSurviveRecreation() {
        val context=RuntimeEnvironment.getApplication()
        val first=ChatHistoryStore(context,"account-a")
        first.put("chat-a","draft","A draft that must survive")
        first.lastChat="chat-a";first.lastProject="project-a";first.lastAgent="pi"
        val restored=ChatHistoryStore(context,"account-a")
        assertEquals("A draft that must survive",restored.text("chat-a","draft"))
        assertEquals("chat-a",restored.lastChat);assertEquals("project-a",restored.lastProject);assertEquals("pi",restored.lastAgent)
        assertEquals("",ChatHistoryStore(context,"account-b").text("chat-a","draft"))
    }
    @Test fun renameAndSoftDeletePreserveOriginalAndUndoRestoresVisibility() {
        val store=ChatHistoryStore(RuntimeEnvironment.getApplication(),"metadata-test")
        val chat=ProjectChat(id="original",title="Original title")
        store.put(chat.id,"title","Renamed");store.flag(chat.id,"pinned",true)
        assertEquals("Renamed",store.title(chat));assertEquals("Original title",chat.title)
        store.flag(chat.id,"deleted",true);assertFalse(store.visible(chat.id))
        store.flag(chat.id,"deleted",false);assertTrue(store.visible(chat.id));assertTrue(store.flag(chat.id,"pinned"))
        store.flag(chat.id,"archived",true);assertFalse(store.visible(chat.id))
    }
    @Test fun recencyUsesCalendarDaysRatherThanElapsedHours() {
        val now=Instant.parse("2026-12-01T00:05:00Z").toEpochMilli();val zone=ZoneId.of("UTC")
        assertEquals("Today",historyGroup(now,now,zone))
        assertEquals("Yesterday",historyGroup(now-600_000,now,zone))
        assertEquals("Previous 7 days",historyGroup(now-3*86_400_000,now,zone))
        assertEquals("Older",historyGroup(now-10*86_400_000,now,zone))
    }
}
