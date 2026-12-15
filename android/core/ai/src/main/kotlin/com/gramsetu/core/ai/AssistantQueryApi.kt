package com.gramsetu.core.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

@Serializable
data class AssistantQueryRequestDto(
    val query: String,
    val language: String,
    @SerialName("top_k")
    val topK: Int = 3,
)

@Serializable
data class AssistantCitationDto(
    @SerialName("doc_id")
    val docId: String,
    val title: String,
    val url: String,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @SerialName("verified_at")
    val verifiedAt: String,
    @SerialName("passage_ref")
    val passageRef: String,
)

@Serializable
data class AssistantEscalationDto(
    val needed: Boolean,
    val reason: String? = null,
    val contact: String? = null,
)

@Serializable
data class AssistantQueryResponseDto(
    val answer: String? = null,
    val language: String,
    val citations: List<AssistantCitationDto> = emptyList(),
    val confidence: Double = 0.0,
    val escalation: AssistantEscalationDto,
)

interface AssistantQueryApi {
    @POST("v1/assistant/query")
    suspend fun query(
        @Header("Authorization") bearerToken: String,
        @Body body: AssistantQueryRequestDto,
    ): Response<AssistantQueryResponseDto>
}
