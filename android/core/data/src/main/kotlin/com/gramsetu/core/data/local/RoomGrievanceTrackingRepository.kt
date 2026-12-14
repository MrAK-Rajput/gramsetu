package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.remote.DuplicateCheckRequestDto
import com.gramsetu.core.data.remote.GrievanceFeedbackRequestDto
import com.gramsetu.core.data.remote.GrievanceReopenRequestDto
import com.gramsetu.core.data.remote.GrievanceTrackingApi
import com.gramsetu.core.data.remote.GrievanceVerifyRequestDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.grievance.GrievanceTimelineEvent
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.repository.GrievanceTrackingRepository
import com.gramsetu.core.domain.sync.UuidV7
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomGrievanceTrackingRepository
    @Inject
    constructor(
        private val trackingApi: GrievanceTrackingApi,
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
        private val json: Json = Json { ignoreUnknownKeys = true },
    ) : GrievanceTrackingRepository {
        constructor(
            trackingApi: GrievanceTrackingApi,
            profileDao: ProfileDao,
            tokenStore: EncryptedTokenStore,
        ) : this(trackingApi, profileDao, tokenStore, Json { ignoreUnknownKeys = true })

        @Volatile
        private var lastError: String? = null

        override fun lastErrorMessage(): String? = lastError

        override suspend fun trackByTrackingId(trackingId: String): TrackedGrievanceResult? {
            lastError = null
            return try {
                val resp = trackingApi.trackPublic(trackingId.trim().uppercase())
                val body = resp.body()
                if (!resp.isSuccessful || body == null) {
                    lastError = ProblemDetailParser.parseMessage(json, resp)
                    null
                } else {
                    TrackedGrievanceResult(
                        id = body.id,
                        trackingId = body.trackingId,
                        tenantId = body.tenantId,
                        category = body.category,
                        status = body.status,
                        priority = body.priority,
                        createdAtIso = body.createdAt,
                        updatedAtIso = body.updatedAt,
                        events =
                            body.events.map { evt ->
                                GrievanceTimelineEvent(
                                    fromStatus = evt.fromStatus,
                                    toStatus = evt.toStatus,
                                    note = null,
                                    createdAtIso = evt.createdAt,
                                )
                            },
                    )
                }
            } catch (e: IOException) {
                lastError = ProblemDetailParser.formatNetworkError(e)
                null
            } catch (_: SerializationException) {
                lastError = "Unexpected server response."
                null
            }
        }

        override suspend fun reopenGrievance(
            grievanceId: String,
            reason: String,
        ): Boolean {
            lastError = null
            val bearer = resolveActiveBearer()
            if (bearer == null) {
                lastError = "Sign in required."
                return false
            }
            return executeBooleanMutation {
                trackingApi.reopen(
                    bearerToken = bearer,
                    idempotencyKey = UuidV7.generate(),
                    grievanceId = grievanceId,
                    body = GrievanceReopenRequestDto(reason = reason.trim()),
                )
            }
        }

        override suspend fun submitFeedback(
            grievanceId: String,
            rating: Int,
            comment: String?,
        ): Boolean {
            lastError = null
            val bearer = resolveActiveBearer()
            if (bearer == null) {
                lastError = "Sign in required."
                return false
            }
            return executeBooleanMutation {
                trackingApi.submitFeedback(
                    bearerToken = bearer,
                    idempotencyKey = UuidV7.generate(),
                    grievanceId = grievanceId,
                    body = GrievanceFeedbackRequestDto(rating = rating, comment = comment?.trim()),
                )
            }
        }

        override suspend fun checkDuplicates(input: DuplicateCheckInput): List<DuplicateCandidate> {
            lastError = null
            val bearer = resolveActiveBearer()
            if (bearer == null) {
                lastError = "Sign in required to check duplicates."
                return emptyList()
            }
            return try {
                val resp =
                    trackingApi.checkDuplicates(
                        bearerToken = bearer,
                        body =
                            DuplicateCheckRequestDto(
                                description = input.description.trim(),
                                category = input.category,
                                latitude = input.latitude,
                                longitude = input.longitude,
                            ),
                    )
                val body = resp.body()
                if (!resp.isSuccessful || body == null) {
                    lastError = ProblemDetailParser.parseMessage(json, resp)
                    emptyList()
                } else {
                    body.candidates.map { dto ->
                        DuplicateCandidate(
                            id = dto.id,
                            trackingId = dto.trackingId,
                            category = dto.category,
                            status = dto.status,
                            description = dto.description,
                            distanceMeters = dto.distanceMeters,
                            textSimilarity = dto.textSimilarity,
                        )
                    }
                }
            } catch (e: IOException) {
                lastError = ProblemDetailParser.formatNetworkError(e)
                emptyList()
            } catch (_: SerializationException) {
                lastError = "Unexpected server response."
                emptyList()
            }
        }

        override suspend fun verifyResolution(
            grievanceId: String,
            rating: Int,
            note: String?,
        ): Boolean {
            lastError = null
            val bearer = resolveActiveBearer()
            if (bearer == null) {
                lastError = "Sign in required."
                return false
            }
            return executeBooleanMutation {
                trackingApi.verifyResolution(
                    bearerToken = bearer,
                    idempotencyKey = UuidV7.generate(),
                    grievanceId = grievanceId,
                    body = GrievanceVerifyRequestDto(rating = rating, note = note?.trim()),
                )
            }
        }

        private suspend fun executeBooleanMutation(call: suspend () -> retrofit2.Response<*>): Boolean {
            return try {
                val resp = call()
                if (!resp.isSuccessful) {
                    lastError = ProblemDetailParser.parseMessage(json, resp)
                }
                resp.isSuccessful
            } catch (e: IOException) {
                lastError = ProblemDetailParser.formatNetworkError(e)
                false
            } catch (_: SerializationException) {
                lastError = "Unexpected server response."
                false
            }
        }

        private suspend fun resolveActiveBearer(): String? {
            val profile = profileDao.getActive() ?: return null
            return tokenStore.getTokens(profile.id)?.accessToken?.let { "Bearer $it" }
        }
    }
