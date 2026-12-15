package com.gramsetu.core.domain.grievance

data class GrievanceTimelineEvent(
    val fromStatus: String?,
    val toStatus: String,
    val note: String?,
    val createdAtIso: String,
)

data class TrackedGrievanceResult(
    val id: String? = null,
    val trackingId: String,
    val tenantId: String,
    val category: String,
    val status: String,
    val priority: String,
    val createdAtIso: String,
    val updatedAtIso: String,
    val events: List<GrievanceTimelineEvent>,
    val isCachedFallback: Boolean = false,
)

data class DuplicateCheckInput(
    val description: String,
    val category: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

data class DuplicateCandidate(
    val id: String,
    val trackingId: String,
    val category: String,
    val status: String,
    val description: String,
    val distanceMeters: Double? = null,
    val textSimilarity: Double = 0.0,
)
