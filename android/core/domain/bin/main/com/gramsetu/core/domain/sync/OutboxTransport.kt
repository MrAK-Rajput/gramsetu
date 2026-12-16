package com.gramsetu.core.domain.sync

sealed interface OutboxDispatchResult {
    data class Acknowledged(
        val serverId: String,
        val serverTrackingId: String?,
    ) : OutboxDispatchResult

    data class TransientFailure(val reason: String) : OutboxDispatchResult

    data class PermanentFailure(val reason: String) : OutboxDispatchResult
}

/**
 * Network boundary for delivering queued outbox entries with `Idempotency-Key = entityUuid`.
 */
interface OutboxTransport {
    suspend fun dispatch(item: OutboxItem): OutboxDispatchResult
}
