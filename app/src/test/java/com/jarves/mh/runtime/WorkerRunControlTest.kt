package com.jarves.mh.runtime

import org.junit.Assert.*
import org.junit.Test

class WorkerRunControlTest {
    @Test fun signalsOnlyExactAttachedSessionAndCoalescesRepeatedRequests() {
        val signals=mutableListOf<Boolean>();val control=WorkerRunControl()
        control.bind("a") {signals+=it}
        assertThrows(IllegalStateException::class.java) {control.setPaused("b",true)}
        control.setPaused("a",true);control.setPaused("a",true);control.setPaused("a",false)
        assertEquals(listOf(true,false),signals)
        control.clear("b");control.setPaused("a",true)
        control.clear("a")
        assertThrows(IllegalStateException::class.java) {control.setPaused("a",false)}
        control.bind("b") {signals+=it};control.setPaused("b",true)
        assertEquals(listOf(true,false,true,true),signals)
    }
    @Test fun failedOrUnsupportedSignalsCanRetryAndNeverReportSuccess() {
        val control=WorkerRunControl();var failed=true;val signals=mutableListOf<Boolean>()
        control.bind("a") {if(failed)error("signal failed");signals+=it}
        assertThrows(IllegalStateException::class.java) {control.setPaused("a",true)}
        failed=false;control.setPaused("a",true);assertEquals(listOf(true),signals)
        assertThrows(IllegalStateException::class.java) {control.bind("b") {}}
        control.clear("a");control.bind("b",null)
        assertThrows(IllegalStateException::class.java) {control.setPaused("b",true)}
    }
}
