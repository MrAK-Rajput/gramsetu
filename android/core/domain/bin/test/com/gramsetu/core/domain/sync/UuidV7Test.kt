package com.gramsetu.core.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class UuidV7Test {
    @Test
    fun `generates RFC 9562 version 7 UUIDs with monotonic timestamp ordering`() {
        val earlier = UuidV7.generate(nowEpochMs = 1_700_000_000_000L)
        val later = UuidV7.generate(nowEpochMs = 1_700_000_000_500L)

        val uuid1 = UUID.fromString(earlier)
        val uuid2 = UUID.fromString(later)

        assertEquals(7, uuid1.version())
        assertEquals(2, uuid1.variant())
        assertEquals(7, uuid2.version())
        assertEquals(2, uuid2.variant())
        assertNotEquals(earlier, later)
        assertTrue(earlier < later)
    }

    @Test
    fun `backoff grows exponentially and stays bounded`() {
        val t0 = 1_000_000L
        val retry1 = BackoffCalculator.nextRetryAtEpochMs(t0, attemptNumber = 1, jitterFraction = 0.0)
        val retry2 = BackoffCalculator.nextRetryAtEpochMs(t0, attemptNumber = 2, jitterFraction = 0.0)
        val retry10 = BackoffCalculator.nextRetryAtEpochMs(t0, attemptNumber = 20, jitterFraction = 0.0)

        assertEquals(t0 + 10_000L, retry1)
        assertEquals(t0 + 20_000L, retry2)
        assertEquals(t0 + 3_600_000L, retry10)
    }
}
