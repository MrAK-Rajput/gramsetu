package com.gramsetu.core.ai

import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.assistant.AssistantCitation
import com.gramsetu.core.domain.assistant.AssistantEscalation
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import com.gramsetu.core.domain.repository.AssistantRepository
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.repository.HubRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import kotlinx.coroutines.flow.first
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
        private val offlineKbMatcher: OfflineVerifiedKbMatcher? = null,
        private val hubRepository: HubRepository? = null,
        private val deltaSyncRepository: DeltaSyncRepository? = null,
        private val onboardingRepository: OnboardingRepository? = null,
    ) : AssistantRepository {
        constructor(
            assistantApi: AssistantQueryApi,
            tokenProvider: ActiveBearerTokenProvider,
        ) : this(
            assistantApi = assistantApi,
            tokenProvider = tokenProvider,
            offlineKbMatcher = null,
            hubRepository = null,
            deltaSyncRepository = null,
            onboardingRepository = null,
        )

        override suspend fun askAssistant(
            query: String,
            language: LanguageCode,
        ): AssistantAnswerResult {
            val cleaned = query.trim()
            val blocked = offlineKbMatcher?.checkSafety(cleaned, language)
            return if (blocked != null) {
                blocked
            } else {
                val remote = fetchRemoteAnswer(cleaned, language)
                remote ?: answerFromLocalVerifiedSources(cleaned, language)
            }
        }

        private suspend fun answerFromLocalVerifiedSources(
            query: String,
            language: LanguageCode,
        ): AssistantAnswerResult {
            val tenantId = onboardingRepository?.preferences?.first()?.selectedTenantId
            val charter = tenantId?.let { runCatching { hubRepository?.observeCharter(it)?.first() }.getOrNull() }
            val schemes = runCatching { deltaSyncRepository?.observeSchemes()?.first() }.getOrNull().orEmpty()
            return offlineKbMatcher?.match(
                query = query,
                language = language,
                syncedCharter = charter,
                syncedSchemes = schemes,
            ) ?: offlineEscalation(language)
        }

        private suspend fun fetchRemoteAnswer(
            query: String,
            language: LanguageCode,
        ): AssistantAnswerResult? {
            val bearer = tokenProvider.getActiveBearerToken()
            val dto =
                if (bearer != null) {
                    try {
                        val resp =
                            assistantApi.query(
                                bearerToken = bearer,
                                body = AssistantQueryRequestDto(query = query, language = language.tag),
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
            val isOfflineMsg =
                dto?.escalation?.needed == true &&
                    dto.escalation.reason?.contains("offline", ignoreCase = true) == true
            return if (dto == null || isOfflineMsg) null else mapToDomain(dto)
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
                    "इस प्रश्न के लिए सत्यापित ऑफ़लाइन जानकारी नहीं मिली और सेवा अभी ऑफ़लाइन है।"
                } else {
                    "No verified offline guide matched this question and online service is unreachable."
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
