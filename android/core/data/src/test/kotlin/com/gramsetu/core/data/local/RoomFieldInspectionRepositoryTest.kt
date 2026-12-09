package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.remote.InspectionApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.field.FieldTaskStatus
import com.gramsetu.core.domain.field.FieldTaskSyncOutcome
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.sync.OutboxEntityType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
class RoomFieldInspectionRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: GramSetuDatabase
    private lateinit var tokenStore: EncryptedTokenStore
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database =
            Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        tokenStore = EncryptedTokenStore(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `refreshes assigned tasks into Room and queues offline report in outbox`() =
        runTest {
            seedFieldWorker()
            var scheduledCount = 0
            val repo =
                RoomFieldInspectionRepository(
                    database = database,
                    inspectionApi = buildMockInspectionApi(),
                    tokenStore = tokenStore,
                    outboxScheduler =
                        object : OutboxScheduler {
                            override fun scheduleImmediateOrWhenOnline() {
                                scheduledCount++
                            }
                        },
                    json = json,
                )

            val syncOutcome = repo.refreshAssignedTasks("gp-alpha", "fw-1")
            assertEquals(FieldTaskSyncOutcome.Synced(1), syncOutcome)

            val cachedTasks = repo.observeAssignedTasks("gp-alpha", "fw-1").first()
            assertEquals(1, cachedTasks.size)
            assertEquals(listOf("Voltage check", "Valve leak"), cachedTasks.first().checklistItems)

            val queued =
                repo.queueOfflineInspectionReport(
                    taskId = "task-101",
                    tenantId = "gp-alpha",
                    authorId = "fw-1",
                    notes = "Pump starter fixed cleanly.",
                    checklistCompleted = listOf("Voltage check"),
                    localEvidencePaths = listOf("/cache/pump.jpg"),
                    latitude = 25.3105,
                    longitude = 82.9702,
                    markCompleted = true,
                )
            assertEquals(SyncStatus.SAVED_ON_DEVICE, queued.syncStatus)
            assertEquals(1, scheduledCount)

            val pendingOutbox = database.outboxDao().getPendingItems(Long.MAX_VALUE)
            assertEquals(1, pendingOutbox.size)
            assertEquals(OutboxEntityType.INSPECTION_REPORT.wireValue, pendingOutbox.first().entityType)

            val updatedTask = repo.observeAssignedTasks("gp-alpha", "fw-1").first().first()
            assertEquals(FieldTaskStatus.COMPLETED, updatedTask.status)
            assertTrue(updatedTask.completedChecklistItems.contains("Voltage check"))
        }

    private suspend fun seedFieldWorker() {
        database.profileDao().insertAndActivate(
            ProfileEntity(
                id = "fw-1",
                tenantId = "gp-alpha",
                username = "fw_alpha",
                displayName = "Field Worker",
                pinHash = "hash",
                pinSalt = "salt",
                language = "en",
                ward = null,
                role = "field_worker",
                failedPinAttempts = 0,
                lockedUntilEpochMs = null,
                isActiveSession = true,
                createdAtEpochMs = 1L,
            ),
        )
        tokenStore.saveTokens("fw-1", accessToken = "tok-fw", refreshToken = "ref-fw")
    }

    private fun buildMockInspectionApi(): InspectionApi {
        val interceptor =
            Interceptor { chain ->
                val jsonBody =
                    """
                    {
                      "items": [
                        {
                          "id": "task-101",
                          "tenant_id": "gp-alpha",
                          "assignee_id": "fw-1",
                          "title": "Inspect Borewell Pump",
                          "checklist_json": {"items": ["Voltage check", "Valve leak"]},
                          "latitude": 25.31,
                          "longitude": 82.97,
                          "status": "assigned",
                          "due_at": null,
                          "updated_at": "2026-12-09T10:00:00Z"
                        }
                      ],
                      "server_time": "2026-12-09T10:01:00Z"
                    }
                    """.trimIndent()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        return Retrofit.Builder()
            .baseUrl("https://api.gramsetu.test/")
            .client(OkHttpClient.Builder().addInterceptor(interceptor).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(InspectionApi::class.java)
    }
}
