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
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.remote.AuthApi
import com.gramsetu.core.data.remote.GramSetuPublicApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.data.security.PinHasher
import com.gramsetu.core.data.sync.OutboxSyncWorker
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.ServerLinkResult
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.OutboxTransport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File

@RunWith(RobolectricTestRunner::class)
class Migration8To9Test {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Test
    fun `migration 8 to 9 backfills outbox owner_profile_id and isolates profile queries`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_test_8_9.db"
            context.deleteDatabase(dbName)
            val dbFile = context.getDatabasePath(dbName)
            dbFile.parentFile?.mkdirs()

            seedV8Database(dbFile)

            val db =
                Room.databaseBuilder(context, GramSetuDatabase::class.java, dbName)
                    .let { with(GramSetuDatabase) { it.addAllMigrations() } }
                    .allowMainThreadQueries()
                    .build()

            try {
                verifyMigratedOwnershipAndWorker(context, db)
            } finally {
                db.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun `linkActiveProfileOnline auto-registers unlinked offline profile, migrates local IDs, and triggers sync`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db =
                Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            val tokenStore = EncryptedTokenStore(context)
            var scheduledSyncs = 0
            val scheduler =
                object : OutboxScheduler {
                    override fun scheduleImmediateOrWhenOnline() {
                        scheduledSyncs++
                    }
                }

            try {
                val outboxRepo = seedUnlinkedOfflineProfile(db)
                val retrofit = buildLinkingRetrofit()

                val profileRepo =
                    RoomProfileRepository(
                        profileDao = db.profileDao(),
                        authApi = retrofit.create(AuthApi::class.java),
                        publicApi = retrofit.create(GramSetuPublicApi::class.java),
                        tokenStore = tokenStore,
                        json = json,
                        outboxDao = db.outboxDao(),
                        outboxScheduler = scheduler,
                    )

                val result = profileRepo.linkActiveProfileOnline("1234")
                assertTrue(result is ServerLinkResult.Linked)
                val linked = (result as ServerLinkResult.Linked).profile
                assertEquals("srv-user-99", linked.id)
                assertTrue(linked.isServerLinked)
                assertEquals("jwt-acc-1", tokenStore.getTokens("srv-user-99")?.accessToken)
                assertEquals(1, outboxRepo.observeGrievancesForProfile("gp-1", "srv-user-99").first().size)
                assertEquals(1, outboxRepo.observePendingCountForProfile("srv-user-99").first())
                assertTrue(scheduledSyncs >= 1)
            } finally {
                db.close()
            }
        }

    private suspend fun verifyMigratedOwnershipAndWorker(
        context: Context,
        db: GramSetuDatabase,
    ) {
        val outboxRepo = RoomOutboxRepository(db.outboxDao(), json)
        val p1Grievances = outboxRepo.observeGrievancesForProfile("gp-1", "p-1").first()
        val p2Grievances = outboxRepo.observeGrievancesForProfile("gp-1", "p-2").first()
        assertEquals(listOf("g-p1"), p1Grievances.map { it.clientUuid })
        assertEquals(listOf("g-p2"), p2Grievances.map { it.clientUuid })
        assertEquals(1, outboxRepo.observePendingCountForProfile("p-1").first())
        assertEquals(1, outboxRepo.observePendingCountForProfile("p-2").first())

        val seenUuids = mutableListOf<String>()
        val transport =
            object : OutboxTransport {
                override suspend fun dispatch(item: OutboxItem): OutboxDispatchResult {
                    seenUuids.add(item.entityUuid)
                    return OutboxDispatchResult.Acknowledged(
                        serverId = "srv-${item.entityUuid}",
                        serverTrackingId = "GS-2026-${item.entityUuid}",
                    )
                }
            }
        val profileRepo = RoomProfileRepository(db.profileDao())
        val worker =
            TestListenableWorkerBuilder<OutboxSyncWorker>(context)
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker =
                            OutboxSyncWorker(
                                appContext,
                                workerParameters,
                                outboxRepo,
                                transport,
                                profileRepo,
                            )
                    },
                )
                .build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf("g-p1"), seenUuids)
        assertEquals(0, outboxRepo.observePendingCountForProfile("p-1").first())
        assertEquals(1, outboxRepo.observePendingCountForProfile("p-2").first())
        val p1Saved = outboxRepo.observeGrievancesForProfile("gp-1", "p-1").first().single()
        val p2Saved = outboxRepo.observeGrievancesForProfile("gp-1", "p-2").first().single()
        assertEquals(SyncStatus.SERVER_ACKNOWLEDGED, p1Saved.syncStatus)
        assertEquals(SyncStatus.SAVED_ON_DEVICE, p2Saved.syncStatus)
    }

    private fun seedV8Database(dbFile: File) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v8 ->
            createV8Tables(v8)
            v8.execSQL(
                "INSERT INTO `profiles` VALUES " +
                    "('p-1', 'gp-1', 'Rampur GP', 'sita', 'Sita', 'h', 's', 'hi', 'W1', 'resident', " +
                    "0, NULL, 1, 100)," +
                    "('p-2', 'gp-1', 'Rampur GP', 'mohan', 'Mohan', 'h', 's', 'en', 'W2', 'resident', " +
                    "0, NULL, 0, 101)",
            )
            v8.execSQL(
                "INSERT INTO `grievance_local` VALUES " +
                    "('g-p1', 'gp-1', 'p-1', NULL, NULL, 'text', 'water', 'P1 complaint', " +
                    "'[]', '[]', NULL, NULL, 'SAVED_ON_DEVICE', NULL, 10, 10)," +
                    "('g-p2', 'gp-1', 'p-2', NULL, NULL, 'text', 'roads', 'P2 complaint', " +
                    "'[]', '[]', NULL, NULL, 'SAVED_ON_DEVICE', NULL, 11, 11)",
            )
            v8.execSQL(
                "INSERT INTO `outbox` (`id`, `entity_type`, `entity_uuid`, `payload_json`, " +
                    "`state`, `attempts`, `next_retry_at_epoch_ms`, `last_error`, " +
                    "`created_at_epoch_ms`) VALUES " +
                    "(1, 'grievance', 'g-p1', '{}', 'SAVED_ON_DEVICE', 0, 0, NULL, 10)," +
                    "(2, 'grievance', 'g-p2', '{}', 'SAVED_ON_DEVICE', 0, 0, NULL, 11)",
            )
            v8.version = 8
        }
    }

    private fun createV8Tables(v8: SQLiteDatabase) {
        createV8AuthAndOutboxTables(v8)
        createV8GrievanceAndInspectionTables(v8)
        createV8HubAndSchemeTables(v8)
    }

    private fun createV8AuthAndOutboxTables(v8: SQLiteDatabase) {
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `profiles` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `tenant_name` TEXT NOT NULL DEFAULT '',
                `username` TEXT NOT NULL, `display_name` TEXT NOT NULL, `pin_hash` TEXT NOT NULL,
                `pin_salt` TEXT NOT NULL, `language` TEXT NOT NULL, `ward` TEXT,
                `role` TEXT NOT NULL, `failed_pin_attempts` INTEGER NOT NULL,
                `locked_until_epoch_ms` INTEGER, `is_active_session` INTEGER NOT NULL,
                `created_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_profiles_tenant_id_username` " +
                "ON `profiles` (`tenant_id`, `username`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `consent_local` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `user_id` TEXT,
                `beneficiary_id` TEXT NOT NULL, `beneficiary_name` TEXT NOT NULL,
                `operator_id` TEXT, `purpose` TEXT NOT NULL, `mode` TEXT NOT NULL,
                `consent_granted` INTEGER NOT NULL, `sync_status` TEXT NOT NULL,
                `created_at_epoch_ms` INTEGER NOT NULL, `server_consent_id` TEXT,
                `withdrawn_at_epoch_ms` INTEGER, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_consent_local_tenant_id_created_at_epoch_ms` " +
                "ON `consent_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `outbox` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `entity_type` TEXT NOT NULL, `entity_uuid` TEXT NOT NULL,
                `payload_json` TEXT NOT NULL, `state` TEXT NOT NULL,
                `attempts` INTEGER NOT NULL, `next_retry_at_epoch_ms` INTEGER NOT NULL,
                `last_error` TEXT, `created_at_epoch_ms` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        v8.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_outbox_entity_uuid` ON `outbox` (`entity_uuid`)")
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_outbox_state_next_retry_at_epoch_ms` " +
                "ON `outbox` (`state`, `next_retry_at_epoch_ms`)",
        )
    }

    private fun createV8GrievanceAndInspectionTables(v8: SQLiteDatabase) {
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `grievance_local` (
                `client_uuid` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `reporter_id` TEXT NOT NULL, `operator_id` TEXT,
                `consent_log_id` TEXT, `channel` TEXT NOT NULL,
                `category` TEXT NOT NULL, `description` TEXT NOT NULL,
                `media_asset_ids_json` TEXT NOT NULL, `local_media_paths_json` TEXT NOT NULL,
                `latitude` REAL, `longitude` REAL, `sync_status` TEXT NOT NULL,
                `server_tracking_id` TEXT, `created_at_epoch_ms` INTEGER NOT NULL,
                `updated_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`client_uuid`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_grievance_local_tenant_id_created_at_epoch_ms` " +
                "ON `grievance_local` (`tenant_id`, `created_at_epoch_ms`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `inspection_report_local` (
                `client_uuid` TEXT NOT NULL, `task_id` TEXT NOT NULL,
                `tenant_id` TEXT NOT NULL, `author_id` TEXT NOT NULL,
                `notes` TEXT NOT NULL, `local_evidence_paths_json` TEXT NOT NULL,
                `evidence_asset_ids_json` TEXT NOT NULL, `checklist_completed_json` TEXT NOT NULL,
                `latitude` REAL, `longitude` REAL, `mark_completed` INTEGER NOT NULL,
                `sync_status` TEXT NOT NULL, `created_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`client_uuid`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_inspection_report_local_task_id_created_at_epoch_ms` " +
                "ON `inspection_report_local` (`task_id`, `created_at_epoch_ms`)",
        )
    }

    private fun createV8HubAndSchemeTables(v8: SQLiteDatabase) {
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `sync_cursor` (
                `tenant_id` TEXT NOT NULL, `resource` TEXT NOT NULL,
                `cursor` TEXT, `last_fetched_at_epoch_ms` INTEGER,
                `last_sync_error` TEXT, PRIMARY KEY(`tenant_id`, `resource`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_notice` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `category` TEXT NOT NULL, `title` TEXT NOT NULL,
                `body` TEXT NOT NULL, `audio_asset_id` TEXT,
                `publish_at_iso` TEXT NOT NULL, `expires_at_iso` TEXT,
                `updated_at_iso` TEXT NOT NULL, `tombstoned` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL,
                `expires_at_epoch_ms` INTEGER, `local_audio_path` TEXT, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_notice_tenant_id_tombstoned_updated_at_iso` " +
                "ON `cached_notice` (`tenant_id`, `tombstoned`, `updated_at_iso`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_directory` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `name` TEXT NOT NULL, `role_type` TEXT NOT NULL,
                `contact` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `updated_at_iso` TEXT NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_directory_tenant_id_role_type_name` " +
                "ON `cached_directory` (`tenant_id`, `role_type`, `name`)",
        )
        createV8WorkFeedSchemeAndTaskTables(v8)
    }

    private fun createV8WorkFeedSchemeAndTaskTables(v8: SQLiteDatabase) {
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_work` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL,
                `title` TEXT NOT NULL, `status` TEXT NOT NULL,
                `budget_text` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `updated_at_iso` TEXT NOT NULL, `fetched_at_epoch_ms` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_work_tenant_id_updated_at_iso` " +
                "ON `cached_work` (`tenant_id`, `updated_at_iso`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_feed` (
                `tenant_id` TEXT NOT NULL, `source_type` TEXT NOT NULL,
                `payload_json` TEXT NOT NULL, `fetched_at_iso` TEXT NOT NULL,
                `expires_at_iso` TEXT, `stale` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`tenant_id`, `source_type`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `cached_scheme` (
                `id` TEXT NOT NULL, `title` TEXT NOT NULL,
                `source_url` TEXT NOT NULL, `publisher` TEXT NOT NULL,
                `language` TEXT NOT NULL, `sector` TEXT NOT NULL,
                `verified_at_iso` TEXT, `status` TEXT NOT NULL,
                `updated_at_iso` TEXT NOT NULL, `tombstoned` INTEGER NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_cached_scheme_tombstoned_updated_at_iso` " +
                "ON `cached_scheme` (`tombstoned`, `updated_at_iso`)",
        )
        v8.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `inspection_task_local` (
                `id` TEXT NOT NULL, `tenant_id` TEXT NOT NULL, `assignee_id` TEXT NOT NULL,
                `title` TEXT NOT NULL, `checklist_json` TEXT NOT NULL,
                `completed_checklist_json` TEXT NOT NULL, `latitude` REAL, `longitude` REAL,
                `status` TEXT NOT NULL, `due_at_iso` TEXT, `updated_at_iso` TEXT NOT NULL,
                `fetched_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        v8.execSQL(
            "CREATE INDEX IF NOT EXISTS " +
                "`index_inspection_task_local_tenant_id_assignee_id_updated_at_iso` " +
                "ON `inspection_task_local` (`tenant_id`, `assignee_id`, `updated_at_iso`)",
        )
    }

    private suspend fun seedUnlinkedOfflineProfile(db: GramSetuDatabase): RoomOutboxRepository {
        val hashed = PinHasher.hash("1234")
        val localProfile =
            ProfileEntity(
                id = "local-offline-u1",
                tenantId = "gp-1",
                tenantName = "Rampur GP",
                username = "sita",
                displayName = "Sita Devi",
                pinHash = hashed.hashBase64,
                pinSalt = hashed.saltBase64,
                language = "hi",
                ward = "Ward 2",
                role = "resident",
                failedPinAttempts = 0,
                lockedUntilEpochMs = null,
                isActiveSession = true,
                syncLinked = false,
                createdAtEpochMs = 100L,
            )
        db.profileDao().insertAndActivate(localProfile)
        val outboxRepo = RoomOutboxRepository(db.outboxDao(), json)
        outboxRepo.saveGrievanceOffline(
            com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput(
                tenantId = "gp-1",
                reporterId = "local-offline-u1",
                operatorId = null,
                consentLogId = null,
                channel = "text",
                category = "water",
                description = "Ward 2 tap leaking",
            ),
        )
        return outboxRepo
    }

    private fun buildLinkingRetrofit(): Retrofit =
        buildRetrofit { chain ->
            val req = chain.request()
            val (code, body) =
                when {
                    req.url.encodedPath.endsWith("auth/login") ->
                        401 to
                            """{"detail":"Invalid username or PIN",""" +
                            """"error_code":"AUTH_INVALID_CREDENTIALS"}"""
                    req.url.encodedPath.endsWith("auth/register") ->
                        201 to
                            """
                            {"access_token":"jwt-acc-1","refresh_token":"jwt-ref-01234567890",
                            "expires_in":900,"role":"resident","tenant_id":"gp-1"}
                            """.trimIndent()
                    req.url.encodedPath.endsWith("me") ->
                        200 to
                            """
                            {"user_id":"srv-user-99","tenant_id":"gp-1","username":"sita",
                            "display_name":"Sita Devi","language":"hi","ward":"Ward 2",
                            "role":"resident","status":"active"}
                            """.trimIndent()
                    else -> 404 to "{}"
                }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Status")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }

    private fun buildRetrofit(interceptor: Interceptor): Retrofit {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        return Retrofit.Builder()
            .baseUrl("https://api.gramsetu.local/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
    }
}
