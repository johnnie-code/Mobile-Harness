package com.jarves.mh.ui

import org.junit.Assert.*
import org.junit.Test

class OperationProgressTest {
    @Test fun stageFractionsWithoutBytesNeverBecomePercentages() {
        assertNull(downloadFraction(null, null, false))
        assertNull(downloadFraction(50, 100, true))
    }
    @Test fun onlyValidDownloadByteCountsProduceProgress() {
        assertEquals(0.25f, downloadFraction(25, 100, false)!!, 0.0001f)
        assertEquals(1f, downloadFraction(Long.MAX_VALUE, Long.MAX_VALUE, false)!!, 0f)
        assertNull(downloadFraction(-1, 100, false))
        assertNull(downloadFraction(101, 100, false))
        assertNull(downloadFraction(1, 0, false))
    }
}
