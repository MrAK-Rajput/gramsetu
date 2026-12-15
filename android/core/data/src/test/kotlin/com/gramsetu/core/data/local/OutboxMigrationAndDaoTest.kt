package com.gramsetu.core.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.OutboxRetryUpdate
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.sync.OutboxSyncWorker
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.OutboxTransport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class FakeFlakyTransport : OutboxTransport {
    var failNext = true
    val seenEntityUuids = mutableListOf<String>()

    override suspend fun dispatch(item: OutboxItem): OutboxDispatchResult {
        seenEntityUuids.add(item.entityUuid)
        return if (failNext) {
            OutboxDispatchResult.TransientFailure("offline timeout")
        } else {
            OutboxDispatchResult.Acknowledged(
                serverId = "srv-1",
                serverTrackingId = "GS-2026-0001",
            )
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class OutboxMigrationAndDaoTest {
    @Test
    fun `migration 2 to 3 preserves v2 tables and adds outbox and grievance_local`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_2_3.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { legacyDb ->
                legacyDb.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `profiles` (
                        `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `username` TEXT NOT NULL,
                        `display_name` TEXT NOT NULL, `pin_hash` TEXT NOT NULL, `pin_salt` TEXT NOT NULL,
                        `language` TEXT NOT NULL, `ward` TEXT, `role` TEXT NOT NULL,
                        `failed_pin_attempts` INTEGER NOT NULL, `locked_until_epoch_ms` INTEGER,
                        `is_active_session` INTEGER NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                legacyDb.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                        "ON `profiles` (`tenant_id`, `username`)",
                )
                legacyDb.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `consent_local` (
                        `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `user_id` TEXT,
                        `beneficiary_id` TEXT NOT NULL, `beneficiary_name` TEXT NOT NULL,
                        `operator_id` TEXT, `purpose` TEXT NOT NULL, `mode` TEXT NOT NULL,
                        `consent_granted` INTEGER NOT NULL, `sync_status` TEXT NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                legacyDb.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                        "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
                )
                legacyDb.execSQL(
                    "INSERT INTO `consent_local` VALUES " +
                        "('c-v2', 'gp-1', 'u-1', 'b-1', 'Meena', 'u-1', 'filing', 'voice', 1, 'SAVED_ON_DEVICE', 50)",
                )
                legacyDb.version = 2
            }

            val migratedDb =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                assertNotNull(migratedDb.consentDao().getById("c-v2"))
                val outboxRepo = RoomOutboxRepository(migratedDb.outboxDao(), Json)
                val draft =
                    outboxRepo.saveGrievanceOffline(
                        CreateGrievanceOfflineInput(
                            tenantId = "gp-1",
                            reporterId = "u-1",
                            operatorId = null,
                            consentLogId = null,
                            channel = "text",
                            category = "water",
                            description = "Pump not working",
                        ),
                    )
                assertEquals(SyncStatus.SAVED_ON_DEVICE, draft.syncStatus)
                assertEquals(1, outboxRepo.observePendingCount().first())
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun `outbox worker retries on failure and marks server acknowledged with tracking id on recovery`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db =
                Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val profileRepo = RoomProfileRepository(db.profileDao())
                db.profileDao().insertAndActivate(
                    ProfileEntity(
                        id = "u-1",
                        tenantId = "gp-1",
                        username = "u-1",
                        displayName = "Resident U1",
                        pinHash = "h",
                        pinSalt = "s",
                        language = "en",
                        ward = null,
                        role = "resident",
                        failedPinAttempts = 0,
                        lockedUntilEpochMs = null,
                        isActiveSession = true,
                        createdAtEpochMs = 1L,
                    ),
                )
                val outboxRepo = RoomOutboxRepository(db.outboxDao(), Json)
                val draft =
                    outboxRepo.saveGrievanceOffline(
                        CreateGrievanceOfflineInput(
                            tenantId = "gp-1",
                            reporterId = "u-1",
                            operatorId = null,
                            consentLogId = null,
                            channel = "voice",
                            category = "water",
                            description = "No water in ward 3",
                        ),
                    )
                val transport = FakeFlakyTransport()

                fun buildWorker(): OutboxSyncWorker {
                    return TestListenableWorkerBuilder<OutboxSyncWorker>(context)
                        .setWorkerFactory(
                            object : WorkerFactory() {
                                override fun createWorker(
                                    appContext: Context,
                                    workerClassName: String,
                                    workerParameters: WorkerParameters,
                                ): ListenableWorker {
                                    return OutboxSyncWorker(
                                        appContext,
                                        workerParameters,
                                        outboxRepo,
                                        transport,
                                        profileRepo,
                                    )
                                }
                            },
                        )
                        .build()
                }

                // 1st attempt fails -> Retry + FAILED_RETRY state
                val firstResult = buildWorker().doWork()
                assertEquals(ListenableWorker.Result.retry(), firstResult)
                val afterFail = outboxRepo.observeGrievances("gp-1").first().single()
                assertEquals(SyncStatus.FAILED_RETRY, afterFail.syncStatus)

                // Simulate backoff window elapsed and network recovery
                val outboxRow = db.outboxDao().getPendingItems(Long.MAX_VALUE).single()
                db.outboxDao().markRetry(
                    OutboxRetryUpdate(
                        outboxId = outboxRow.id,
                        entityUuid = draft.clientUuid,
                        attempts = 1,
                        nextRetryAt = 0L,
                        error = "offline",
                        nowEpochMs = 1L,
                    ),
                )
                transport.failNext = false

                val secondResult = buildWorker().doWork()
                assertEquals(ListenableWorker.Result.success(), secondResult)

                val synced = outboxRepo.observeGrievances("gp-1").first().single()
                assertEquals(SyncStatus.SERVER_ACKNOWLEDGED, synced.syncStatus)
                assertEquals("GS-2026-0001", synced.serverTrackingId)
                assertEquals(0, outboxRepo.observePendingCount().first())
                assertTrue(transport.seenEntityUuids.all { it == draft.clientUuid })
            } finally {
                db.close()
            }
        }
}
