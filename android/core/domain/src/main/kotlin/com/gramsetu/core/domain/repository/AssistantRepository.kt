package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.assistant.AssistantAnswerResult
import com.gramsetu.core.domain.model.LanguageCode

interface AssistantRepository {
    suspend fun askAssistant(
        query: String,
        language: LanguageCode,
    ): AssistantAnswerResult
}
