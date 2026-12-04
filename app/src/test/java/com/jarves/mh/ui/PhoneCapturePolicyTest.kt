package com.jarves.mh.ui

import com.jarves.mh.model.ActivityItem
import org.junit.Assert.*
import org.junit.Test

class PhoneCapturePolicyTest {
    @Test fun idleSavedChatsAreNotInventedRunningTasks() {
        assertNull(phoneCurrentTaskFilter(AppUiState()))
    }
    @Test fun activeRunAndApprovalUseRealState() {
        assertEquals(PhoneTaskFilter.RUNNING,phoneCurrentTaskFilter(AppUiState(isRunning=true)))
        assertEquals(PhoneTaskFilter.REVIEW,phoneCurrentTaskFilter(AppUiState(changes=listOf(com.jarves.mh.model.ChangeItem("file.kt",1,0)))))
    }
    @Test fun completedAndStoppedRunsStaySeparate() {
        assertEquals(PhoneTaskFilter.DONE,phoneCurrentTaskFilter(AppUiState(taskFinishedAtMillis=100)))
        assertEquals(PhoneTaskFilter.FAILED,phoneCurrentTaskFilter(AppUiState(taskFinishedAtMillis=100,liveProcess=listOf(ActivityItem("Task stopped","Network unavailable")))))
    }
    @Test fun relativeAgeIsClampedAndUsesRealElapsedTime() {
        val now=10_000_000L
        assertEquals("now",phoneRelativeTime(now+1000,now))
        assertEquals("3h",phoneRelativeTime(now-3*60*60*1000,now))
        assertEquals("2d",phoneRelativeTime(now-2*24*60*60*1000,now))
        assertEquals("Today",phoneHistoryDateLabel(now,now))
        assertEquals("Yesterday",phoneHistoryDateLabel(now-24*60*60*1000,now))
    }
    @Test fun greetingUsesLocalHourAndNeverInventsAccountIdentity() {
        assertEquals("Good afternoon, akuma101j.",phoneGreeting(14,"akuma101j"))
        assertEquals("Good morning.",phoneGreeting(9,""))
        assertEquals("Good evening.",phoneGreeting(22,""))
    }
}
