package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.CachedNoticeEntity
import com.gramsetu.core.data.local.db.DeltaSyncDao
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.local.db.SyncCursorEntity
import com.gramsetu.core.data.remote.DeltaChangeItemDto
import com.gramsetu.core.data.remote.DeltaSyncApi
import com.gramsetu.core.data.remote.GuestTokenRequestDto
import com.gramsetu.core.data.remote.NoticeDeltaPayloadDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.DeltaSyncOutcome
import com.gramsetu.core.domain.sync.FreshnessRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomDeltaSyncRepository
    @Inject
    constructor(
        private val deltaSyncDao: DeltaSyncDao,
        private val deltaSyncApi: DeltaSyncApi,
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
        private val json: Json,
    ) : DeltaSyncRepository {
        override fun observeNotices(tenantId: String): Flow<List<CachedNotice>> {
            return deltaSyncDao.observeActiveNotices(tenantId).map { rows -> rows.map { it.toDomain() } }
        }

        override fun observeFreshness(
            tenantId: String,
            resource: String,
        ): Flow<FreshnessRecord?> {
            return deltaSyncDao.observeCursor(tenantId, resource).map { it?.toDomain() }
        }

        override suspend fun syncNotices(
            tenantId: String,
            bearerToken: String?,
        ): DeltaSyncOutcome {
            val existingCursor = deltaSyncDao.getCursor(tenantId, RESOURCE_NOTICES)
            val outcome =
                try {
                    val resolvedBearer = resolveBearerToken(tenantId, bearerToken)
                    if (resolvedBearer == null) {
                        recordOfflineError(tenantId, existingCursor, "No sync token available; keeping cache")
                    } else {
                        drainNoticePages(tenantId, resolvedBearer, existingCursor)
                    }
                } catch (e: IOException) {
                    recordOfflineError(tenantId, existingCursor, e.message ?: "Offline")
                } catch (e: SerializationException) {
                    recordOfflineError(tenantId, existingCursor, e.message ?: "Malformed payload")
                }
            return outcome
        }

        private suspend fun resolveBearerToken(
            tenantId: String,
            explicitBearer: String?,
        ): String? {
            if (!explicitBearer.isNullOrBlank()) {
                return if (explicitBearer.startsWith("Bearer ")) explicitBearer else "Bearer $explicitBearer"
            }
            val active = profileDao.getActive()
            val stored = active?.let { tokenStore.getTokens(it.id) }
            val result: String? =
                if (stored != null) {
                    "Bearer ${stored.accessToken}"
                } else {
                    val guestResp = deltaSyncApi.issueGuestToken(GuestTokenRequestDto(tenantId))
                    guestResp.body()?.accessToken?.let { "Bearer $it" }
                }
            return result
        }

        private suspend fun drainNoticePages(
            tenantId: String,
            bearer: String,
            initialCursor: SyncCursorEntity?,
        ): DeltaSyncOutcome {
            var currentCursor = initialCursor?.cursor
            var hasMore = true
            var totalApplied = 0
            var totalTombstones = 0
            var fetchedAt = System.currentTimeMillis()
            var errorText: String? = null

            while (hasMore && errorText == null) {
                val resp =
                    deltaSyncApi.fetchChanges(
                        bearerToken = bearer,
                        resource = RESOURCE_NOTICES,
                        cursor = currentCursor,
                    )
                val body = resp.body()
                if (!resp.isSuccessful || body == null) {
                    errorText = "HTTP ${resp.code()}"
                } else {
                    fetchedAt = System.currentTimeMillis()
                    val (upserts, tombstones) = partitionNoticeItems(tenantId, body.items, fetchedAt)
                    totalApplied += upserts.size
                    totalTombstones += tombstones.size
                    currentCursor = body.cursor
                    hasMore = body.hasMore && body.items.isNotEmpty()
                    deltaSyncDao.applyNoticeDeltaBatch(
                        upserts = upserts,
                        tombstoneIds = tombstones,
                        cursorEntity =
                            SyncCursorEntity(
                                tenantId = tenantId,
                                resource = RESOURCE_NOTICES,
                                cursor = currentCursor,
                                lastFetchedAtEpochMs = fetchedAt,
                                lastSyncError = null,
                            ),
                    )
                }
            }

            return if (errorText != null) {
                recordOfflineError(tenantId, initialCursor, errorText)
            } else {
                DeltaSyncOutcome(
                    resource = RESOURCE_NOTICES,
                    appliedCount = totalApplied,
                    tombstoneCount = totalTombstones,
                    fetchedAtEpochMs = fetchedAt,
                    offlineFallback = false,
                )
            }
        }

        private fun partitionNoticeItems(
            tenantId: String,
            items: List<DeltaChangeItemDto>,
            fetchedAt: Long,
        ): Pair<List<CachedNoticeEntity>, List<String>> {
            val upserts = mutableListOf<CachedNoticeEntity>()
            val tombstones = mutableListOf<String>()
            for (item in items) {
                if (item.tombstone) {
                    tombstones.add(item.id)
                } else {
                    val payload = json.decodeFromJsonElement<NoticeDeltaPayloadDto>(item.payload)
                    upserts.add(
                        CachedNoticeEntity(
                            id = item.id,
                            tenantId = tenantId,
                            category = payload.category,
                            title = payload.title,
                            body = payload.body,
                            audioAssetId = payload.audioAssetId,
                            publishAtIso = payload.publishAt,
                            expiresAtIso = payload.expiresAt,
                            updatedAtIso = item.updatedAt,
                            tombstoned = 0,
                            fetchedAtEpochMs = fetchedAt,
                            expiresAtEpochMs =
                                payload.expiresAt?.let {
                                    runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
                                },
                        ),
                    )
                }
            }
            return upserts to tombstones
        }

        private suspend fun recordOfflineError(
            tenantId: String,
            existingCursor: SyncCursorEntity?,
            message: String,
        ): DeltaSyncOutcome {
            deltaSyncDao.upsertCursor(
                SyncCursorEntity(
                    tenantId = tenantId,
                    resource = RESOURCE_NOTICES,
                    cursor = existingCursor?.cursor,
                    lastFetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                    lastSyncError = message,
                ),
            )
            return DeltaSyncOutcome(
                resource = RESOURCE_NOTICES,
                appliedCount = 0,
                tombstoneCount = 0,
                fetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                offlineFallback = true,
                errorMessage = message,
            )
        }

        companion object {
            const val RESOURCE_NOTICES = "notices"
        }
    }
