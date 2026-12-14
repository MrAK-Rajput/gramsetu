package com.gramsetu.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.sync.BackoffCalculator
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxTransport
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlin.random.Random

/**
 * WorkManager worker draining the active profile's Room outbox when network connectivity is available.
 */
@HiltWorker
class OutboxSyncWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val outboxRepository: OutboxRepository,
        private val outboxTransport: OutboxTransport,
        private val profileRepository: ProfileRepository,
    ) : CoroutineWorker(appContext, workerParams) {
        override suspend fun doWork(): Result {
            val active = profileRepository.activeProfile.first() ?: return Result.success()
            outboxRepository.recoverStuckSyncing()
            val now = System.currentTimeMillis()
            val pending = outboxRepository.getPendingItemsForProfile(active.id, now)
            var shouldRetry = false

            for (item in pending) {
                outboxRepository.markSyncing(item.id, item.entityUuid)
                when (val outcome = outboxTransport.dispatch(item)) {
                    is OutboxDispatchResult.Acknowledged -> {
                        outboxRepository.markAcknowledged(
                            outboxId = item.id,
                            entityType = item.entityType,
                            entityUuid = item.entityUuid,
                            serverTrackingId = outcome.serverTrackingId,
                            serverId = outcome.serverId,
                        )
                    }
                    is OutboxDispatchResult.TransientFailure -> {
                        val nextAttempt = item.attempts + 1
                        val nextRetryAt =
                            BackoffCalculator.nextRetryAtEpochMs(
                                nowEpochMs = System.currentTimeMillis(),
                                attemptNumber = nextAttempt,
                                jitterFraction = Random.nextDouble(0.0, 0.2),
                            )
                        outboxRepository.markRetry(
                            outboxId = item.id,
                            entityUuid = item.entityUuid,
                            attempts = nextAttempt,
                            nextRetryAtEpochMs = nextRetryAt,
                            error = outcome.reason,
                        )
                        shouldRetry = true
                    }
                    is OutboxDispatchResult.PermanentFailure -> {
                        val nextAttempt = item.attempts + 1
                        outboxRepository.markPermanentFailure(
                            outboxId = item.id,
                            entityUuid = item.entityUuid,
                            attempts = nextAttempt,
                            error = outcome.reason,
                        )
                    }
                }
            }

            return if (shouldRetry) Result.retry() else Result.success()
        }
    }
