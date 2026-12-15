package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

@Serializable
data class InspectionTaskDto(
    @SerialName("id")
    val id: String,
    @SerialName("tenant_id")
    val tenantId: String,
    @SerialName("assignee_id")
    val assigneeId: String,
    @SerialName("title")
    val title: String,
    @SerialName("checklist_json")
    val checklistJson: JsonObject,
    @SerialName("latitude")
    val latitude: Double? = null,
    @SerialName("longitude")
    val longitude: Double? = null,
    @SerialName("status")
    val status: String,
    @SerialName("due_at")
    val dueAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String,
)

@Serializable
data class InspectionTaskListResponseDto(
    @SerialName("items")
    val items: List<InspectionTaskDto>,
    @SerialName("server_time")
    val serverTime: String,
)

@Serializable
data class InspectionReportCreateDto(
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

@Serializable
data class InspectionReportResponseDto(
    @SerialName("id")
    val id: String,
    @SerialName("client_uuid")
    val clientUuid: String,
    @SerialName("task_id")
    val taskId: String,
    @SerialName("task_status")
    val taskStatus: String,
)

interface InspectionApi {
    @GET("v1/inspections/tasks")
    suspend fun listTasks(
        @Header("Authorization") bearerToken: String,
        @Query("status_filter") statusFilter: String? = null,
    ): Response<InspectionTaskListResponseDto>

    @POST("v1/inspections/reports")
    suspend fun submitReport(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: InspectionReportCreateDto,
    ): Response<InspectionReportResponseDto>
}
