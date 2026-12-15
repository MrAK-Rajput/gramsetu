package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.CachedNoticeEntity
import com.gramsetu.core.data.local.db.CachedSchemeEntity
import com.gramsetu.core.data.local.db.DeltaSyncDao
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.local.db.SyncCursorEntity
import com.gramsetu.core.data.remote.DeltaChangeItemDto
import com.gramsetu.core.data.remote.DeltaSyncApi
import com.gramsetu.core.data.remote.GuestTokenRequestDto
import com.gramsetu.core.data.remote.NoticeDeltaPayloadDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.remote.SchemeDeltaPayloadDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.repository.DeltaSyncRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.CachedScheme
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
        private val guestModeStateStore: GuestModeStateStore,
    ) : DeltaSyncRepository {
        override fun observeNotices(tenantId: String): Flow<List<CachedNotice>> {
            return deltaSyncDao.observeActiveNotices(tenantId).map { rows -> rows.map { it.toDomain() } }
        }

        override fun observeSchemes(): Flow<List<CachedScheme>> {
            return deltaSyncDao.observeActiveSchemes().map { rows -> rows.map { it.toDomain() } }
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
        ): DeltaSyncOutcome =
            syncResource(tenantId, RESOURCE_NOTICES, bearerToken) { items, cursorEntity, fetchedAt ->
                val (upserts, tombstones) = partitionNoticeItems(tenantId, items, fetchedAt)
                deltaSyncDao.applyNoticeDeltaBatch(upserts, tombstones, cursorEntity)
                upserts.size to tombstones.size
            }

        override suspend fun syncSchemes(
            tenantId: String,
            bearerToken: String?,
        ): DeltaSyncOutcome =
            syncResource(tenantId, RESOURCE_SCHEMES, bearerToken) { items, cursorEntity, fetchedAt ->
                val (upserts, tombstones) = partitionSchemeItems(items, fetchedAt)
                deltaSyncDao.applySchemeDeltaBatch(upserts, tombstones, cursorEntity)
                upserts.size to tombstones.size
            }

        private suspend fun syncResource(
            tenantId: String,
            resource: String,
            bearerToken: String?,
            applyPage: suspend (List<DeltaChangeItemDto>, SyncCursorEntity, Long) -> Pair<Int, Int>,
        ): DeltaSyncOutcome {
            val existingCursor = deltaSyncDao.getCursor(tenantId, resource)
            val outcome =
                try {
                    val resolvedBearer = resolveBearerToken(tenantId, bearerToken)
                    if (resolvedBearer == null) {
                        recordOfflineError(
                            tenantId,
                            resource,
                            existingCursor,
                            "No sync token available; keeping cache",
                        )
                    } else {
                        drainResourcePages(tenantId, resource, resolvedBearer, existingCursor, applyPage)
                    }
                } catch (e: IOException) {
                    recordOfflineError(tenantId, resource, existingCursor, ProblemDetailParser.formatNetworkError(e))
                } catch (_: SerializationException) {
                    recordOfflineError(tenantId, resource, existingCursor, "Unexpected server payload.")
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
            val active = if (guestModeStateStore.isGuestActive()) null else profileDao.getActive()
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

        private suspend fun drainResourcePages(
            tenantId: String,
            resource: String,
            bearer: String,
            initialCursor: SyncCursorEntity?,
            applyPage: suspend (List<DeltaChangeItemDto>, SyncCursorEntity, Long) -> Pair<Int, Int>,
        ): DeltaSyncOutcome {
            var currentCursor = initialCursor?.cursor
            var lastCommittedCursor = initialCursor
            var hasMore = true
            var totalApplied = 0
            var totalTombstones = 0
            var fetchedAt = System.currentTimeMillis()
            var errorText: String? = null

            while (hasMore && errorText == null) {
                val resp =
                    deltaSyncApi.fetchChanges(
                        bearerToken = bearer,
                        resource = resource,
                        cursor = currentCursor,
                    )
                val body = resp.body()
                if (!resp.isSuccessful || body == null) {
                    errorText = "HTTP ${resp.code()}"
                } else {
                    fetchedAt = System.currentTimeMillis()
                    currentCursor = body.cursor
                    hasMore = body.hasMore && body.items.isNotEmpty()
                    val cursorEntity =
                        SyncCursorEntity(
                            tenantId = tenantId,
                            resource = resource,
                            cursor = currentCursor,
                            lastFetchedAtEpochMs = fetchedAt,
                            lastSyncError = null,
                        )
                    val (applied, tombstoned) = applyPage(body.items, cursorEntity, fetchedAt)
                    lastCommittedCursor = cursorEntity
                    totalApplied += applied
                    totalTombstones += tombstoned
                }
            }

            return if (errorText != null) {
                recordOfflineError(tenantId, resource, lastCommittedCursor, errorText)
            } else {
                DeltaSyncOutcome(
                    resource = resource,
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
                    val titleEn =
                        payload.titleEn?.takeIf { it.isNotBlank() }
                            ?: payload.title.substringAfter(" / ", payload.title).trim()
                    val titleHi =
                        payload.titleHi?.takeIf { it.isNotBlank() }
                            ?: if (" / " in payload.title) payload.title.substringBefore(" / ").trim() else ""
                    val bodyEn = payload.bodyEn?.takeIf { it.isNotBlank() } ?: payload.body
                    val bodyHi = payload.bodyHi?.takeIf { it.isNotBlank() }.orEmpty()
                    upserts.add(
                        CachedNoticeEntity(
                            id = item.id,
                            tenantId = tenantId,
                            category = payload.category,
                            title = titleEn,
                            body = bodyEn,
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
                            titleHi = titleHi,
                            bodyHi = bodyHi,
                        ),
                    )
                }
            }
            return upserts to tombstones
        }

        private fun partitionSchemeItems(
            items: List<DeltaChangeItemDto>,
            fetchedAt: Long,
        ): Pair<List<CachedSchemeEntity>, List<String>> {
            val upserts = mutableListOf<CachedSchemeEntity>()
            val tombstones = mutableListOf<String>()
            for (item in items) {
                if (item.tombstone) {
                    tombstones.add(item.id)
                } else {
                    val payload = json.decodeFromJsonElement<SchemeDeltaPayloadDto>(item.payload)
                    upserts.add(
                        CachedSchemeEntity(
                            id = item.id,
                            title = payload.title,
                            sourceUrl = payload.sourceUrl,
                            publisher = payload.publisher,
                            language = payload.language,
                            sector = payload.sector,
                            verifiedAtIso = payload.verifiedAt,
                            status = payload.status,
                            updatedAtIso = item.updatedAt,
                            tombstoned = 0,
                            fetchedAtEpochMs = fetchedAt,
                        ),
                    )
                }
            }
            return upserts to tombstones
        }

        private suspend fun recordOfflineError(
            tenantId: String,
            resource: String,
            existingCursor: SyncCursorEntity?,
            message: String,
        ): DeltaSyncOutcome {
            deltaSyncDao.upsertCursor(
                SyncCursorEntity(
                    tenantId = tenantId,
                    resource = resource,
                    cursor = existingCursor?.cursor,
                    lastFetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                    lastSyncError = message,
                ),
            )
            return DeltaSyncOutcome(
                resource = resource,
                appliedCount = 0,
                tombstoneCount = 0,
                fetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                offlineFallback = true,
                errorMessage = message,
            )
        }

        companion object {
            const val RESOURCE_NOTICES = "notices"
            const val RESOURCE_SCHEMES = "schemes"
        }
    }
