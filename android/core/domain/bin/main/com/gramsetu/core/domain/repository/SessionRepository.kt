package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface SessionRepository {
    val sessionMode: Flow<SessionMode?>

    suspend fun enterGuestMode(
        tenantId: String,
        tenantName: String,
    )

    suspend fun startSahayakSession(
        operator: UserProfile,
        beneficiaryId: String,
        beneficiaryName: String,
        consentLogId: String,
    )

    suspend fun endAssistedOrGuestSession()
}
