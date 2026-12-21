package com.eclipsevault.droplet

import com.eclipsevault.droplet.core.desktop.RetryPlan
import org.junit.Assert.*
import org.junit.Test

class DesktopRetryTest {
    @Test fun immediateThenThreeBoundedStages() {
        val expected = (0L..120_000L step 5_000L).toList() +
            (7L..32L step 5L).map { it * 60_000 } +
            (62L..152L step 30L).map { it * 60_000 }
        val actual = generateSequence(RetryPlan.nextAfter(-1L), RetryPlan::nextAfter).take(36).toList()
        assertEquals(expected, actual)
        assertNull(RetryPlan.nextAfter(152 * 60_000L))
        assertNull(RetryPlan.nextAfter(24 * 60 * 60_000L))
    }

    @Test fun slowCallsAndRestartsSkipMissedSlots() {
        assertEquals(15_000L, RetryPlan.nextAfter(12_700))
        assertEquals(420_000L, RetryPlan.nextAfter(120_001))
        assertEquals(3_720_000L, RetryPlan.nextAfter(1_920_001))
        assertEquals(RetryPlan.END, RetryPlan.nextAfter(RetryPlan.END - 1))
    }
}
