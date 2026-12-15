package com.gramsetu.core.domain.assistant

data class AssistantCitation(
    val docId: String,
    val title: String,
    val url: String,
    val publishedAt: String? = null,
    val verifiedAt: String,
    val passageRef: String,
)

data class AssistantEscalation(
    val needed: Boolean,
    val reason: String? = null,
    val contact: String? = null,
)

data class AssistantAnswerResult(
    val answer: String?,
    val language: String,
    val citations: List<AssistantCitation>,
    val confidence: Double,
    val escalation: AssistantEscalation,
)
