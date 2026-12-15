package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult

interface GrievanceTrackingRepository {
    fun lastErrorMessage(): String? = null

    suspend fun trackByTrackingId(trackingId: String): TrackedGrievanceResult?

    suspend fun reopenGrievance(
        grievanceId: String,
        reason: String,
    ): Boolean

    suspend fun submitFeedback(
        grievanceId: String,
        rating: Int,
        comment: String?,
    ): Boolean

    suspend fun checkDuplicates(input: DuplicateCheckInput): List<DuplicateCandidate> = emptyList()

    suspend fun verifyResolution(
        grievanceId: String,
        rating: Int = 5,
        note: String? = null,
    ): Boolean = false
}
