package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.ConsentDao
import com.gramsetu.core.data.local.db.ConsentLocalEntity
import com.gramsetu.core.data.local.db.OutboxEntity
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.remote.AuthApi
import com.gramsetu.core.data.remote.ConsentWithdrawalRequestDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.model.ConsentRecord
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.CaptureConsentInput
import com.gramsetu.core.domain.repository.ConsentRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.UuidV7
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class QueuedConsentPayload(
    @SerialName("client_uuid")
    val clientUuid: String,
    val purpose: String,
    val mode: String,
    @SerialName("beneficiary_id")
    val beneficiaryId: String? = null,
    @SerialName("operator_id")
    val operatorId: String? = null,
)

@Singleton
class RoomConsentRepository
    @Inject
    constructor(
        private val consentDao: ConsentDao,
        private val outboxScheduler: OutboxScheduler? = null,
        private val authApi: AuthApi? = null,
        private val profileDao: ProfileDao? = null,
        private val tokenStore: EncryptedTokenStore? = null,
        private val json: Json = Json { encodeDefaults = true },
    ) : ConsentRepository {
        constructor(consentDao: ConsentDao) : this(consentDao, null, null, null, null, Json)

        override fun observeConsentsForTenant(tenantId: String): Flow<List<ConsentRecord>> {
            return consentDao.observeByTenant(tenantId).map { list -> list.map { it.toDomain() } }
        }

        override suspend fun recordConsent(input: CaptureConsentInput): ConsentRecord {
            require(input.beneficiaryName.isNotBlank()) { "Beneficiary name is required." }
            require(input.consentGranted) { "Explicit consent confirmation is required." }
            val now = System.currentTimeMillis()
            val consentUuid = UuidV7.generate(now)
            val entity =
                ConsentLocalEntity(
                    id = consentUuid,
                    tenantId = input.tenantId,
                    userId = input.operatorId,
                    beneficiaryId = UUID.randomUUID().toString(),
                    beneficiaryName = input.beneficiaryName.trim(),
                    operatorId = input.operatorId,
                    purpose = input.purpose.trim(),
                    mode = input.mode.wireValue,
                    consentGranted = true,
                    syncStatus = SyncStatus.SAVED_ON_DEVICE.name,
                    createdAtEpochMs = now,
                )
            val outbox =
                OutboxEntity(
                    entityType = OutboxEntityType.CONSENT.wireValue,
                    entityUuid = consentUuid,
                    payloadJson =
                        json.encodeToString(
                            QueuedConsentPayload(
                                clientUuid = consentUuid,
                                purpose = entity.purpose,
                                mode = entity.mode,
                                beneficiaryId = null,
                                operatorId = input.operatorId,
                            ),
                        ),
                    state = SyncStatus.SAVED_ON_DEVICE.name,
                    attempts = 0,
                    nextRetryAtEpochMs = now,
                    createdAtEpochMs = now,
                    ownerProfileId = input.operatorId.orEmpty(),
                )
            consentDao.insertConsentWithOutbox(entity, outbox)
            outboxScheduler?.scheduleImmediateOrWhenOnline()
            return entity.toDomain()
        }

        override suspend fun getById(consentId: String): ConsentRecord? {
            return consentDao.getById(consentId)?.toDomain()
        }

        override suspend fun withdrawConsent(
            consentId: String,
            reason: String?,
        ): Boolean {
            val local = consentDao.getById(consentId) ?: return false
            val targetId = local.serverConsentId ?: local.id
            val active = profileDao?.getActive()
            val bearer = active?.let { tokenStore?.getTokens(it.id)?.accessToken }?.let { "Bearer $it" }
            val api = authApi
            val success =
                if (api != null && bearer != null) {
                    try {
                        val resp =
                            api.withdrawConsent(
                                bearerToken = bearer,
                                consentId = targetId,
                                body = ConsentWithdrawalRequestDto(reason = reason),
                            )
                        resp.isSuccessful
                    } catch (_: IOException) {
                        false
                    }
                } else {
                    false
                }
            if (success) {
                consentDao.markWithdrawn(consentId, System.currentTimeMillis())
            }
            return success
        }
    }
