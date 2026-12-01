package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class KageNavigationPolicyTest {
    @Test fun detailDesktopAndModalFlowsHideBottomBar() {
        assertFalse(showKageBottomBar("Chat",true,false,false))
        assertFalse(showKageBottomBar("Cloud PC",false,false,false))
        listOf("Agents","Settings","Projects","Chat").forEach { route ->
            assertFalse(showKageBottomBar(route,false,true,false))
            assertFalse(showKageBottomBar(route,false,false,true))
        }
        assertTrue(showKageBottomBar("Agents",true,false,false))
        assertTrue(showKageBottomBar("Settings",true,false,false))
        assertTrue(showKageBottomBar("Chat",false,false,false))
    }
}
