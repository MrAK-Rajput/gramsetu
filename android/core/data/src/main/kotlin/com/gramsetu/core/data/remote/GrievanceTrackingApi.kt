package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

@Serializable
data class PublicTrackingEventDto(
    @SerialName("from_status")
    val fromStatus: String? = null,
    @SerialName("to_status")
    val toStatus: String,
    @SerialName("created_at")
    val createdAt: String,
)

@Serializable
data class PublicTrackingResponseDto(
    val id: String? = null,
    @SerialName("tracking_id")
    val trackingId: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val category: String,
    val status: String,
    val priority: String,
    @SerialName("created_at")
    val createdAt: String,
    @SerialName("updated_at")
    val updatedAt: String,
    val events: List<PublicTrackingEventDto>,
)

@Serializable
data class GrievanceReopenRequestDto(
    val reason: String,
)

@Serializable
data class GrievanceFeedbackRequestDto(
    val rating: Int,
    val comment: String? = null,
)

@Serializable
data class GrievanceVerifyRequestDto(
    val rating: Int = 5,
    val note: String? = null,
)

@Serializable
data class GrievanceStatusSummaryDto(
    val id: String,
    @SerialName("tracking_id")
    val trackingId: String,
    val status: String,
)

@Serializable
data class GrievanceEventItemDto(
    val id: String,
    @SerialName("to_status")
    val toStatus: String,
    val note: String? = null,
)

@Serializable
data class DuplicateCheckRequestDto(
    val description: String,
    val category: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
data class DuplicateCandidateDto(
    val id: String,
    @SerialName("tracking_id")
    val trackingId: String,
    val category: String,
    val status: String,
    val description: String,
    @SerialName("distance_meters")
    val distanceMeters: Double? = null,
    @SerialName("text_similarity")
    val textSimilarity: Double = 0.0,
)

@Serializable
data class DuplicateCheckResponseDto(
    @SerialName("match_mode")
    val matchMode: String,
    val candidates: List<DuplicateCandidateDto> = emptyList(),
)

interface GrievanceTrackingApi {
    @GET("v1/grievances/track/{trackingId}")
    suspend fun trackPublic(
        @Path("trackingId") trackingId: String,
    ): Response<PublicTrackingResponseDto>

    @POST("v1/grievances/{grievanceId}/reopen")
    suspend fun reopen(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Path("grievanceId") grievanceId: String,
        @Body body: GrievanceReopenRequestDto,
    ): Response<GrievanceStatusSummaryDto>

    @POST("v1/grievances/{grievanceId}/feedback")
    suspend fun submitFeedback(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Path("grievanceId") grievanceId: String,
        @Body body: GrievanceFeedbackRequestDto,
    ): Response<GrievanceEventItemDto>

    @POST("v1/grievances/duplicate-check")
    suspend fun checkDuplicates(
        @Header("Authorization") bearerToken: String,
        @Body body: DuplicateCheckRequestDto,
    ): Response<DuplicateCheckResponseDto>

    @POST("v1/grievances/{grievanceId}/verify")
    suspend fun verifyResolution(
        @Header("Authorization") bearerToken: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Path("grievanceId") grievanceId: String,
        @Body body: GrievanceVerifyRequestDto,
    ): Response<GrievanceStatusSummaryDto>
}
