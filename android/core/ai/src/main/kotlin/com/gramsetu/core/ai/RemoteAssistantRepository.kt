package com.gramsetu.core.ai

import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.assistant.AssistantCitation
import com.gramsetu.core.domain.assistant.AssistantEscalation
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import com.gramsetu.core.domain.repository.AssistantRepository
import kotlinx.serialization.SerializationException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteAssistantRepository
    @Inject
    constructor(
        private val assistantApi: AssistantQueryApi,
        private val tokenProvider: ActiveBearerTokenProvider,
    ) : AssistantRepository {
        override suspend fun askAssistant(
            query: String,
            language: LanguageCode,
        ): AssistantAnswerResult {
            val bearer = tokenProvider.getActiveBearerToken()
            val body =
                if (bearer != null) {
                    try {
                        val resp =
                            assistantApi.query(
                                bearerToken = bearer,
                                body = AssistantQueryRequestDto(query = query.trim(), language = language.tag),
                            )
                        resp.body()?.takeIf { resp.isSuccessful }
                    } catch (_: IOException) {
                        null
                    } catch (_: SerializationException) {
                        null
                    }
                } else {
                    null
                }
            return body?.let(::mapToDomain) ?: offlineEscalation(language)
        }

        private fun mapToDomain(dto: AssistantQueryResponseDto): AssistantAnswerResult {
            return AssistantAnswerResult(
                answer = dto.answer,
                language = dto.language,
                citations =
                    dto.citations.map { c ->
                        AssistantCitation(
                            docId = c.docId,
                            title = c.title,
                            url = c.url,
                            publishedAt = c.publishedAt,
                            verifiedAt = c.verifiedAt,
                            passageRef = c.passageRef,
                        )
                    },
                confidence = dto.confidence,
                escalation =
                    AssistantEscalation(
                        needed = dto.escalation.needed,
                        reason = dto.escalation.reason,
                        contact = dto.escalation.contact,
                    ),
            )
        }

        private fun offlineEscalation(language: LanguageCode): AssistantAnswerResult {
            val reason =
                if (language == LanguageCode.HINDI) {
                    "सहायक सेवा ऑफ़लाइन है या सत्यापित संदर्भ उपलब्ध नहीं है।"
                } else {
                    "Assistant service is offline or verified sources cannot be reached."
                }
            return AssistantAnswerResult(
                answer = null,
                language = language.tag,
                citations = emptyList(),
                confidence = 0.0,
                escalation =
                    AssistantEscalation(
                        needed = true,
                        reason = reason,
                        contact = DEFAULT_ESCALATION_CONTACT,
                    ),
            )
        }

        private companion object {
            const val DEFAULT_ESCALATION_CONTACT = "Gram Panchayat Sachiv / JJM Helpline 1916"
        }
    }
