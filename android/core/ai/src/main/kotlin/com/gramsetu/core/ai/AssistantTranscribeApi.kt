package com.gramsetu.core.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
data class AssistantTranscribeRequestDto(
    @SerialName("audio_base64")
    val audioBase64: String,
    val language: String,
    val mime: String,
)

@Serializable
data class AssistantTranscribeResponseDto(
    val text: String,
    val language: String,
    val confidence: Double,
    val provider: String,
)

interface AssistantTranscribeApi {
    @POST("v1/assistant/transcribe")
    suspend fun transcribe(
        @Header("Authorization") bearerToken: String,
        @Body body: AssistantTranscribeRequestDto,
    ): Response<AssistantTranscribeResponseDto>
}
