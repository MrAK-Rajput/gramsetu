package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
data class GrievanceCreateDto(
    @SerialName("client_uuid")
    val clientUuid: String,
    val channel: String,
    val category: String,
    val description: String,
    @SerialName("operator_id")
    val operatorId: String? = null,
    @SerialName("consent_log_id")
    val consentLogId: String? = null,
    @SerialName("audio_asset_id")
    val audioAssetId: String? = null,
    @SerialName("media_asset_ids")
    val mediaAssetIds: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("location_label")
    val locationLabel: String? = null,
)

@Serializable
data class GrievanceResponseDto(
    val id: String,
    @SerialName("client_uuid")
    val clientUuid: String,
    @SerialName("tracking_id")
    val trackingId: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val status: String,
    @SerialName("created_at")
    val createdAt: String,
)

@Serializable
data class SyncBatchItemDto(
    @SerialName("entity_type")
    val entityType: String,
    @SerialName("client_uuid")
    val clientUuid: String,
    val payload: JsonObject,
)

@Serializable
data class SyncBatchRequestDto(
    val items: List<SyncBatchItemDto>,
)

@Serializable
data class SyncBatchResultItemDto(
    @SerialName("client_uuid")
    val clientUuid: String,
    @SerialName("entity_type")
    val entityType: String,
    @SerialName("server_id")
    val serverId: String,
    val replayed: Boolean,
    @SerialName("server_tracking_id")
    val serverTrackingId: String? = null,
    @SerialName("created_at")
    val createdAt: String,
)

@Serializable
data class SyncBatchResponseDto(
    val results: List<SyncBatchResultItemDto>,
)

interface GrievanceSyncApi {
    @POST("v1/grievances")
    suspend fun createGrievance(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: GrievanceCreateDto,
    ): Response<GrievanceResponseDto>

    @POST("v1/sync/batch")
    suspend fun syncBatch(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body body: SyncBatchRequestDto,
    ): Response<SyncBatchResponseDto>
}
