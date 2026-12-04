package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class CommaUpdateFlowTest {
    @Test fun downloadDoesNotInstallAndInstallReturnKeepsReady() {
        var state: AppUpdateStatus? = AppUpdateStatus.AVAILABLE
        state = UpdateTransitions.next(state, UpdateEvent.DOWNLOAD)
        assertEquals(AppUpdateStatus.DOWNLOADING, state)
        assertEquals(UpdateAction.NONE, UpdatePresentation.action(state))
        state = UpdateTransitions.next(state, UpdateEvent.VERIFIED)
        assertEquals(AppUpdateStatus.READY, state)
        assertEquals(UpdateAction.INSTALL, UpdatePresentation.action(state))
        state = UpdateTransitions.next(state, UpdateEvent.INSTALL)
        assertEquals(AppUpdateStatus.INSTALLING, state)
        state = UpdateTransitions.next(state, UpdateEvent.INSTALL_RETURNED)
        assertEquals(AppUpdateStatus.READY, state)
        // Cancelling Android's installer must not trigger another download.
        assertEquals(UpdateAction.INSTALL, UpdatePresentation.action(state))
    }
    @Test fun cancellationAndFailureCanBeRetriedAndStaleCompletionIsIgnored() {
        val cancelled = UpdateTransitions.next(AppUpdateStatus.DOWNLOADING, UpdateEvent.CANCEL_DOWNLOAD)
        assertEquals(AppUpdateStatus.AVAILABLE, cancelled)
        assertEquals(cancelled, UpdateTransitions.next(cancelled, UpdateEvent.VERIFIED))
        val failed = UpdateTransitions.next(AppUpdateStatus.DOWNLOADING, UpdateEvent.DOWNLOAD_FAILED)
        assertEquals(AppUpdateStatus.ERROR, failed)
        assertEquals(UpdateAction.DOWNLOAD, UpdatePresentation.action(failed))
        assertEquals(AppUpdateStatus.DOWNLOADING, UpdateTransitions.next(failed, UpdateEvent.DOWNLOAD))
    }
    @Test fun permissionRoundTripDoesNotDownloadOrInstallByItself() {
        val permission = UpdateTransitions.next(AppUpdateStatus.READY, UpdateEvent.NEED_PERMISSION)
        assertEquals(UpdateAction.PERMISSION, UpdatePresentation.action(permission))
        assertEquals(AppUpdateStatus.READY, UpdateTransitions.next(permission, UpdateEvent.INSTALL_RETURNED))
        assertEquals(AppUpdateStatus.AVAILABLE, UpdateTransitions.next(AppUpdateStatus.AVAILABLE, UpdateEvent.INSTALL))
    }
    @Test fun progressUsesActualBytesAndClampsInvalidDisplayInput() {
        assertEquals(.25f, UpdatePresentation.fraction(250,1000))
        assertEquals(1f, UpdatePresentation.fraction(1100,1000))
        assertEquals(0f, UpdatePresentation.fraction(10,0))
        assertEquals("1.5", UpdatePresentation.megabytes(1_500_000))
    }
    @Test fun homeNeverTreatsAnIdleConversationAsCompleted() {
        assertNull(commaCurrentGroup(AppUiState()))
        assertEquals("In progress", commaCurrentGroup(AppUiState(isRunning=true)))
        assertEquals("Needs review", commaCurrentGroup(AppUiState(changes=listOf(com.jarves.mh.model.ChangeItem("a.kt",1,0)))))
        assertEquals("Needs review", commaCurrentGroup(AppUiState(isRunning=true, changes=listOf(com.jarves.mh.model.ChangeItem("a.kt",1,0)))))
    }
    @Test fun routesReplaceOldFourAreaShellWithoutDroppingSettings() {
        assertEquals(listOf("Home","Inbox","Tasks","Drive","Plugins"),commaRoutes.map {it.title})
        assertEquals(5,commaRoutes.map {it.destination}.distinct().size)
    }
}
