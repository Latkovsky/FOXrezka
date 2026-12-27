package com.latkovsky.rezka

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateThrottleTest {
    @Test
    fun checksImmediatelyWhenThereIsNoPreviousTimestamp() {
        assertTrue(updateCheckAllowed(0L, 100L))
        assertTrue(updateCheckAllowed(-1L, 100L))
    }

    @Test
    fun throttlesChecksUntilTwelveHoursHavePassed() {
        val lastCheck = 1_000_000L
        assertFalse(updateCheckAllowed(lastCheck, lastCheck + UPDATE_CHECK_INTERVAL_MS - 1L))
        assertTrue(updateCheckAllowed(lastCheck, lastCheck + UPDATE_CHECK_INTERVAL_MS))
    }

    @Test
    fun clockMovingBackwardsDoesNotAllowAnotherCheck() {
        assertFalse(updateCheckAllowed(10_000L, 9_000L))
    }
}
