package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.ConsentDao
import com.gramsetu.core.data.local.db.ConsentLocalEntity
import com.gramsetu.core.domain.model.ConsentRecord
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.CaptureConsentInput
import com.gramsetu.core.domain.repository.ConsentRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomConsentRepository
    @Inject
    constructor(
        private val consentDao: ConsentDao,
    ) : ConsentRepository {
        override fun observeConsentsForTenant(tenantId: String): Flow<List<ConsentRecord>> {
            return consentDao.observeByTenant(tenantId).map { list -> list.map { it.toDomain() } }
        }

        override suspend fun recordConsent(input: CaptureConsentInput): ConsentRecord {
            require(input.beneficiaryName.isNotBlank()) { "Beneficiary name is required." }
            require(input.consentGranted) { "Explicit consent confirmation is required." }
            val entity =
                ConsentLocalEntity(
                    id = UUID.randomUUID().toString(),
                    tenantId = input.tenantId,
                    userId = input.operatorId,
                    beneficiaryId = UUID.randomUUID().toString(),
                    beneficiaryName = input.beneficiaryName.trim(),
                    operatorId = input.operatorId,
                    purpose = input.purpose.trim(),
                    mode = input.mode.wireValue,
                    consentGranted = true,
                    syncStatus = SyncStatus.SAVED_ON_DEVICE.name,
                    createdAtEpochMs = System.currentTimeMillis(),
                )
            consentDao.insert(entity)
            return entity.toDomain()
        }

        override suspend fun getById(consentId: String): ConsentRecord? {
            return consentDao.getById(consentId)?.toDomain()
        }
    }
