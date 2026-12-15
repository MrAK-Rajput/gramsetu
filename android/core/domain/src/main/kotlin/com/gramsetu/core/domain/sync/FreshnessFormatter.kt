package com.gramsetu.core.domain.sync

sealed interface FreshnessRelativeTime {
    data object NeverSynced : FreshnessRelativeTime

    data object JustNow : FreshnessRelativeTime

    data class MinutesAgo(val minutes: Long) : FreshnessRelativeTime

    data class HoursAgo(val hours: Long) : FreshnessRelativeTime

    data class DaysAgo(val days: Long) : FreshnessRelativeTime
}

/**
 * Deterministic elapsed-time formatter for offline freshness labels (testable without Android framework).
 */
object FreshnessFormatter {
    private const val ONE_MINUTE_MS = 60_000L
    private const val ONE_HOUR_MS = 3_600_000L
    private const val ONE_DAY_MS = 86_400_000L

    fun formatElapsed(
        lastFetchedAtEpochMs: Long?,
        nowEpochMs: Long,
    ): FreshnessRelativeTime {
        val elapsedMs = lastFetchedAtEpochMs?.let { (nowEpochMs - it).coerceAtLeast(0L) }
        return when {
            elapsedMs == null -> FreshnessRelativeTime.NeverSynced
            elapsedMs < ONE_MINUTE_MS -> FreshnessRelativeTime.JustNow
            elapsedMs < ONE_HOUR_MS -> FreshnessRelativeTime.MinutesAgo(elapsedMs / ONE_MINUTE_MS)
            elapsedMs < ONE_DAY_MS -> FreshnessRelativeTime.HoursAgo(elapsedMs / ONE_HOUR_MS)
            else -> FreshnessRelativeTime.DaysAgo(elapsedMs / ONE_DAY_MS)
        }
    }
}
