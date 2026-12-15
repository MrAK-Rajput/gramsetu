package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
data class MediaUploadUrlRequestDto(
    @SerialName("client_uuid")
    val clientUuid: String? = null,
    val mime: String,
    @SerialName("size_bytes")
    val sizeBytes: Int,
    val checksum: String,
)

@Serializable
data class MediaUploadUrlResponseDto(
    @SerialName("media_asset_id")
    val mediaAssetId: String,
    @SerialName("object_key")
    val objectKey: String,
    @SerialName("upload_url")
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    @SerialName("expires_in_seconds")
    val expiresInSeconds: Int,
)

interface MediaUploadApi {
    @POST("v1/media/upload-url")
    suspend fun createUploadUrl(
        @Header("Authorization") bearerToken: String,
        @Body body: MediaUploadUrlRequestDto,
    ): Response<MediaUploadUrlResponseDto>
}
