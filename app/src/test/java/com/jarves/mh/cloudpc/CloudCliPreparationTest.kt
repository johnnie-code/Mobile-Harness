package com.jarves.mh.cloudpc

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class CloudCliPreparationTest {
    @Test fun installedCliDoesNotInstallAgain() = runBlocking {
        var installs=0
        prepareCloudCli({true},{installs++},{})
        assertEquals(0,installs)
    }
    @Test fun missingCliInstallsAndVerifiesBeforeLaunch() = runBlocking {
        val calls=mutableListOf<String>();var installed=false
        prepareCloudCli({calls.add("inspect");installed},{calls.add("install");installed=true},{})
        assertEquals(listOf("inspect","install","inspect"),calls)
    }
    @Test fun installerSuccessWithoutBinaryFailsInsteadOfOpening() = runBlocking {
        var failed=false
        try {prepareCloudCli({false},{},{})} catch(_:IllegalStateException) {failed=true}
        assertTrue(failed)
    }
    @Test fun cancellationDoesNotVerifyOrLaunch() = runBlocking {
        var checks=0;var cancelled=false
        try {prepareCloudCli({checks++;false},{throw CancellationException("stop")},{})}
        catch(_:CancellationException) {cancelled=true}
        assertTrue(cancelled);assertEquals(1,checks)
    }
}
