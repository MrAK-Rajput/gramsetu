package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.GrievanceLocalEntity
import com.gramsetu.core.data.local.db.InspectionReportLocalEntity
import com.gramsetu.core.data.local.db.InspectionTaskLocalEntity
import com.gramsetu.core.data.local.db.OutboxEntity
import com.gramsetu.core.data.remote.InspectionApi
import com.gramsetu.core.data.remote.InspectionTaskDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.field.FieldTaskStatus
import com.gramsetu.core.domain.field.FieldTaskSyncOutcome
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.FieldInspectionRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.UuidV7
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class QueuedInspectionReportPayload(
    @SerialName("client_uuid")
    val clientUuid: String,
    @SerialName("task_id")
    val taskId: String,
    @SerialName("notes")
    val notes: String,
    @SerialName("evidence_asset_ids")
    val evidenceAssetIds: List<String> = emptyList(),
    @SerialName("checklist_completed")
    val checklistCompleted: List<String> = emptyList(),
    @SerialName("latitude")
    val latitude: Double? = null,
    @SerialName("longitude")
    val longitude: Double? = null,
    @SerialName("mark_completed")
    val markCompleted: Boolean = true,
)

@Singleton
class RoomFieldInspectionRepository
    @Inject
    constructor(
        private val database: GramSetuDatabase,
        private val inspectionApi: InspectionApi,
        private val tokenStore: EncryptedTokenStore,
        private val outboxScheduler: OutboxScheduler,
        private val json: Json,
    ) : FieldInspectionRepository {
        private val inspectionDao get() = database.inspectionDao()

        override fun observeAssignedTasks(
            tenantId: String,
            assigneeId: String,
        ): Flow<List<InspectionTaskItem>> {
            return inspectionDao.observeAssignedTasks(tenantId, assigneeId).map { rows ->
                rows.map { it.toDomain(json) }
            }
        }

        override fun observeReportsForTask(taskId: String): Flow<List<InspectionReportSubmission>> {
            return inspectionDao.observeReportsForTask(taskId).map { rows ->
                rows.map { it.toDomain(json) }
            }
        }

        override suspend fun refreshAssignedTasks(
            tenantId: String,
            assigneeId: String,
        ): FieldTaskSyncOutcome {
            val activeProfile = database.profileDao().getActive()
            val tokens = activeProfile?.let { tokenStore.getTokens(it.id) }
            return if (activeProfile == null || tokens == null) {
                FieldTaskSyncOutcome.OfflineFallback("Sign in required to refresh tasks; showing saved tasks.")
            } else {
                fetchAndCacheTasks("Bearer ${tokens.accessToken}", tenantId, assigneeId)
            }
        }

        @Suppress("LongParameterList")
        override suspend fun queueOfflineInspectionReport(
            taskId: String,
            tenantId: String,
            authorId: String,
            notes: String,
            checklistCompleted: List<String>,
            localEvidencePaths: List<String>,
            latitude: Double?,
            longitude: Double?,
            markCompleted: Boolean,
        ): InspectionReportSubmission {
            val now = System.currentTimeMillis()
            val clientUuid = UuidV7.generate(now)
            val nowIso = Instant.ofEpochMilli(now).toString()
            val nextStatus = if (markCompleted) FieldTaskStatus.COMPLETED else FieldTaskStatus.IN_PROGRESS
            val report =
                InspectionReportLocalEntity(
                    clientUuid = clientUuid,
                    taskId = taskId,
                    tenantId = tenantId,
                    authorId = authorId,
                    notes = notes.trim(),
                    localEvidencePathsJson = GrievanceLocalEntity.encodeList(localEvidencePaths, json),
                    evidenceAssetIdsJson = GrievanceLocalEntity.encodeList(emptyList(), json),
                    checklistCompletedJson = GrievanceLocalEntity.encodeList(checklistCompleted, json),
                    latitude = latitude,
                    longitude = longitude,
                    markCompleted = markCompleted,
                    syncStatus = SyncStatus.SAVED_ON_DEVICE.name,
                    createdAtEpochMs = now,
                )
            val batchPayload =
                QueuedInspectionReportPayload(
                    clientUuid = clientUuid,
                    taskId = taskId,
                    notes = notes.trim(),
                    evidenceAssetIds = emptyList(),
                    checklistCompleted = checklistCompleted,
                    latitude = latitude,
                    longitude = longitude,
                    markCompleted = markCompleted,
                )
            val outbox =
                OutboxEntity(
                    entityType = OutboxEntityType.INSPECTION_REPORT.wireValue,
                    entityUuid = clientUuid,
                    payloadJson = json.encodeToString(batchPayload),
                    state = SyncStatus.SAVED_ON_DEVICE.name,
                    attempts = 0,
                    nextRetryAtEpochMs = now,
                    createdAtEpochMs = now,
                    ownerProfileId = authorId,
                )
            inspectionDao.queueReportWithTaskUpdate(
                report = report,
                outbox = outbox,
                nextTaskStatus = nextStatus.wireValue,
                completedChecklistJson = GrievanceLocalEntity.encodeList(checklistCompleted, json),
                updatedAtIso = nowIso,
            )
            outboxScheduler.scheduleImmediateOrWhenOnline()
            return report.toDomain(json)
        }

        private suspend fun fetchAndCacheTasks(
            bearer: String,
            tenantId: String,
            assigneeId: String,
        ): FieldTaskSyncOutcome {
            return try {
                val response = inspectionApi.listTasks(bearerToken = bearer)
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    FieldTaskSyncOutcome.OfflineFallback("HTTP ${response.code()} while syncing field tasks.")
                } else {
                    val now = System.currentTimeMillis()
                    val entities = body.items.map { it.toEntity(now) }
                    inspectionDao.replaceAssignedTasks(tenantId, assigneeId, entities)
                    FieldTaskSyncOutcome.Synced(entities.size)
                }
            } catch (e: IOException) {
                FieldTaskSyncOutcome.OfflineFallback(ProblemDetailParser.formatNetworkError(e))
            } catch (_: SerializationException) {
                FieldTaskSyncOutcome.OfflineFallback("Unexpected task payload from server.")
            }
        }

        private fun InspectionTaskDto.toEntity(fetchedAt: Long): InspectionTaskLocalEntity {
            val checklist =
                (checklistJson["items"] as? JsonArray)?.mapNotNull {
                    runCatching { it.jsonPrimitive.content }.getOrNull()
                }.orEmpty()
            val completed =
                (checklistJson["completed"] as? JsonArray)?.mapNotNull {
                    runCatching { it.jsonPrimitive.content }.getOrNull()
                }.orEmpty()
            return InspectionTaskLocalEntity(
                id = id,
                tenantId = tenantId,
                assigneeId = assigneeId,
                title = title,
                checklistJson = GrievanceLocalEntity.encodeList(checklist, json),
                completedChecklistJson = GrievanceLocalEntity.encodeList(completed, json),
                latitude = latitude,
                longitude = longitude,
                status = status,
                dueAtIso = dueAt,
                updatedAtIso = updatedAt,
                fetchedAtEpochMs = fetchedAt,
            )
        }
    }
