package com.gramsetu.core.domain.sync

import kotlin.math.min

/**
 * Bounded exponential backoff with jitter per `SYNC_PROTOCOL.md`.
 */
object BackoffCalculator {
    private const val BASE_DELAY_MS = 10_000L
    private const val MAX_DELAY_MS = 3_600_000L

    fun nextRetryAtEpochMs(
        nowEpochMs: Long,
        attemptNumber: Int,
        jitterFraction: Double = 0.0,
    ): Long {
        val clampedExponent = (attemptNumber - 1).coerceIn(0, 12)
        val exponential = BASE_DELAY_MS * (1L shl clampedExponent)
        val bounded = min(exponential, MAX_DELAY_MS)
        val clampedJitter = jitterFraction.coerceIn(0.0, 0.25)
        val jitterMs = (bounded * clampedJitter).toLong()
        return nowEpochMs + bounded + jitterMs
    }
}
