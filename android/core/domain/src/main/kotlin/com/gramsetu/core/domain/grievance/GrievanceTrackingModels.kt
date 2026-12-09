package com.gramsetu.core.domain.grievance

data class GrievanceTimelineEvent(
    val fromStatus: String?,
    val toStatus: String,
    val note: String?,
    val createdAtIso: String,
)

data class TrackedGrievanceResult(
    val trackingId: String,
    val tenantId: String,
    val category: String,
    val status: String,
    val priority: String,
    val createdAtIso: String,
    val updatedAtIso: String,
    val events: List<GrievanceTimelineEvent>,
)
