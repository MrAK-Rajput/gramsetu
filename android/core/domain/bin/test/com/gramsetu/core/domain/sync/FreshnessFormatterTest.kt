package com.gramsetu.core.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class FreshnessFormatterTest {
    @Test
    fun `formats never synced, just now, minutes, hours, and days`() {
        val now = 1_765_000_000_000L
        assertEquals(FreshnessRelativeTime.NeverSynced, FreshnessFormatter.formatElapsed(null, now))
        assertEquals(FreshnessRelativeTime.JustNow, FreshnessFormatter.formatElapsed(now - 25_000L, now))
        assertEquals(
            FreshnessRelativeTime.MinutesAgo(5L),
            FreshnessFormatter.formatElapsed(now - 5 * 60_000L, now),
        )
        assertEquals(
            FreshnessRelativeTime.HoursAgo(3L),
            FreshnessFormatter.formatElapsed(now - 3 * 3_600_000L, now),
        )
        assertEquals(
            FreshnessRelativeTime.DaysAgo(2L),
            FreshnessFormatter.formatElapsed(now - 2 * 86_400_000L, now),
        )
    }
}
