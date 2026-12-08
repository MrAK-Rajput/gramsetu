package com.gramsetu.core.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.OutboxTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkManagerOutboxScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : OutboxScheduler {
        override fun scheduleImmediateOrWhenOnline() {
            val constraints =
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            val request =
                OneTimeWorkRequestBuilder<OutboxSyncWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        private companion object {
            const val UNIQUE_WORK_NAME = "gramsetu_outbox_sync"
        }
    }

/**
 * Interim transport deferring delivery until T-031 wires the idempotent Retrofit client.
 */
@Singleton
class DeferredOutboxTransport
    @Inject
    constructor() : OutboxTransport {
        override suspend fun dispatch(item: OutboxItem): OutboxDispatchResult {
            return OutboxDispatchResult.TransientFailure("Server sync endpoint not yet wired.")
        }
    }
