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
data class GuestTokenRequestDto(
    @SerialName("tenant_id")
    val tenantId: String,
)

@Serializable
data class GuestTokenResponseDto(
    @SerialName("access_token")
    val accessToken: String,
)

@Serializable
data class DeltaChangeItemDto(
    val id: String,
    val resource: String,
    val tombstone: Boolean = false,
    @SerialName("updated_at")
    val updatedAt: String,
    val payload: JsonObject,
)

@Serializable
data class DeltaChangesResponseDto(
    val resource: String,
    val cursor: String? = null,
    @SerialName("has_more")
    val hasMore: Boolean,
    @SerialName("server_time")
    val serverTime: String,
    val items: List<DeltaChangeItemDto>,
)

@Serializable
data class NoticeDeltaPayloadDto(
    @SerialName("tenant_id")
    val tenantId: String,
    val category: String,
    val title: String,
    val body: String,
    @SerialName("title_en")
    val titleEn: String? = null,
    @SerialName("title_hi")
    val titleHi: String? = null,
    @SerialName("body_en")
    val bodyEn: String? = null,
    @SerialName("body_hi")
    val bodyHi: String? = null,
    @SerialName("audio_asset_id")
    val audioAssetId: String? = null,
    @SerialName("publish_at")
    val publishAt: String,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    val status: String,
)

@Serializable
data class SchemeDeltaPayloadDto(
    val title: String,
    @SerialName("source_url")
    val sourceUrl: String,
    val publisher: String,
    val language: String,
    val sector: String,
    @SerialName("verified_at")
    val verifiedAt: String? = null,
    val status: String,
)

interface DeltaSyncApi {
    @POST("v1/auth/guest")
    suspend fun issueGuestToken(
        @Body body: GuestTokenRequestDto,
    ): Response<GuestTokenResponseDto>

    @GET("v1/sync/changes")
    suspend fun fetchChanges(
        @Header("Authorization") bearerToken: String,
        @Query("resource") resource: String,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int = 50,
    ): Response<DeltaChangesResponseDto>
}
