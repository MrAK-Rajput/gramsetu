package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.model.ConsentMode
import com.gramsetu.core.domain.model.ConsentRecord
import kotlinx.coroutines.flow.Flow

data class CaptureConsentInput(
    val tenantId: String,
    val operatorId: String?,
    val beneficiaryName: String,
    val purpose: String,
    val mode: ConsentMode,
    val consentGranted: Boolean,
)

interface ConsentRepository {
    fun observeConsentsForTenant(tenantId: String): Flow<List<ConsentRecord>>

    suspend fun recordConsent(input: CaptureConsentInput): ConsentRecord

    suspend fun getById(consentId: String): ConsentRecord?

    suspend fun withdrawConsent(
        consentId: String,
        reason: String? = null,
    ): Boolean = false
}
