package com.gramsetu.core.data.local

import android.content.Context
import com.gramsetu.core.data.local.db.CachedDirectoryEntity
import com.gramsetu.core.data.local.db.CachedFeedEntity
import com.gramsetu.core.data.local.db.CachedNoticeEntity
import com.gramsetu.core.data.local.db.CachedWorkEntity
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.SyncCursorEntity
import com.gramsetu.core.data.remote.CharterResponseDto
import com.gramsetu.core.data.remote.FeedCacheResponseDto
import com.gramsetu.core.data.remote.GuestTokenRequestDto
import com.gramsetu.core.data.remote.HubNoticeDto
import com.gramsetu.core.data.remote.MandiPayloadDto
import com.gramsetu.core.data.remote.PanchayatHubApi
import com.gramsetu.core.data.remote.PortalPayloadDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.remote.WeatherPayloadDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.CharterService
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.HubRefreshResult
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.MandiPriceRow
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PortalLinkItem
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.repository.HubRepository
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomHubRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val database: GramSetuDatabase,
        private val hubApi: PanchayatHubApi,
        private val okHttpClient: OkHttpClient,
        private val tokenStore: EncryptedTokenStore,
        private val json: Json,
    ) : HubRepository {
        private val hubDao get() = database.hubDao()
        private val deltaDao get() = database.deltaSyncDao()
        private val guestModeStateStore = GuestModeStateStore(context)

        override fun observeActiveNotices(
            tenantId: String,
            nowEpochMs: Long,
        ): Flow<List<CachedNotice>> {
            return hubDao.observeNonExpiredNotices(tenantId, nowEpochMs).map { rows ->
                rows.map { it.toDomain() }
            }
        }

        override fun observeDirectory(tenantId: String): Flow<List<DirectoryItem>> {
            return hubDao.observeDirectory(tenantId).map { rows -> rows.map { it.toDomain() } }
        }

        override fun observeWorks(tenantId: String): Flow<List<PublicWorkItem>> {
            return hubDao.observeWorks(tenantId).map { rows -> rows.map { it.toDomain() } }
        }

        override fun observeCharter(tenantId: String): Flow<CachedCharter?> {
            return hubDao.observeFeed(tenantId, SOURCE_CHARTER).map { entity ->
                entity?.let { decodeCharter(it) }
            }
        }

        override fun observeWeather(tenantId: String): Flow<WeatherFeedCard?> {
            return hubDao.observeFeed(tenantId, SOURCE_WEATHER).map { entity ->
                entity?.let { decodeWeather(it) }
            }
        }

        override fun observeMandi(tenantId: String): Flow<MandiFeedCard?> {
            return hubDao.observeFeed(tenantId, SOURCE_MANDI).map { entity ->
                entity?.let { decodeMandi(it) }
            }
        }

        override fun observePortals(tenantId: String): Flow<PortalFeedCard?> {
            return hubDao.observeFeed(tenantId, SOURCE_PORTAL).map { entity ->
                entity?.let { decodePortals(it) }
            }
        }

        override fun observeHubFreshness(tenantId: String): Flow<FreshnessRecord?> {
            return deltaDao.observeCursor(tenantId, CURSOR_RESOURCE_HUB).map { it?.toDomain() }
        }

        override suspend fun purgeExpiredNotices(
            tenantId: String,
            nowEpochMs: Long,
        ): Int = hubDao.purgeExpiredNotices(tenantId, nowEpochMs)

        override suspend fun refreshHub(
            tenantId: String,
            forceRefresh: Boolean,
        ): HubRefreshResult {
            val existingCursor = deltaDao.getCursor(tenantId, CURSOR_RESOURCE_HUB)
            val outcome =
                try {
                    val bearer = resolveBearerToken(tenantId)
                    if (bearer == null) {
                        recordOfflineError(tenantId, existingCursor, "Not signed in — showing saved info.")
                    } else {
                        syncAllHubResources(tenantId, bearer, forceRefresh)
                    }
                } catch (e: IOException) {
                    recordOfflineError(tenantId, existingCursor, ProblemDetailParser.formatNetworkError(e))
                } catch (_: SerializationException) {
                    recordOfflineError(tenantId, existingCursor, "Unexpected server response.")
                }
            return outcome
        }

        private suspend fun resolveBearerToken(tenantId: String): String? {
            val active = if (guestModeStateStore.isGuestActive()) null else database.profileDao().getActive()
            val stored = active?.let { tokenStore.getTokens(it.id) }
            val result: String? =
                if (stored != null) {
                    "Bearer ${stored.accessToken}"
                } else {
                    hubApi.issueGuestToken(GuestTokenRequestDto(tenantId)).body()?.accessToken?.let {
                        "Bearer $it"
                    }
                }
            return result
        }

        private suspend fun syncAllHubResources(
            tenantId: String,
            bearer: String,
            forceRefresh: Boolean,
        ): HubRefreshResult {
            val now = System.currentTimeMillis()
            val existingCursor = deltaDao.getCursor(tenantId, CURSOR_RESOURCE_HUB)
            hubDao.purgeExpiredNotices(tenantId, now)

            val errors = mutableListOf<String>()
            var coreSuccessCount = 0
            if (syncNoticesResource(tenantId, bearer, now, errors)) coreSuccessCount += 1
            if (syncDirectoryResource(tenantId, bearer, now, errors)) coreSuccessCount += 1
            if (syncWorksResource(tenantId, bearer, now, errors)) coreSuccessCount += 1
            syncCharterAndFeeds(tenantId, bearer, forceRefresh, now, errors)

            return if (coreSuccessCount == 0 && errors.isNotEmpty()) {
                recordOfflineError(tenantId, existingCursor, errors.first())
            } else {
                val partialWarning = errors.firstOrNull()
                deltaDao.upsertCursor(
                    SyncCursorEntity(
                        tenantId = tenantId,
                        resource = CURSOR_RESOURCE_HUB,
                        cursor = null,
                        lastFetchedAtEpochMs = now,
                        lastSyncError = partialWarning,
                    ),
                )
                HubRefreshResult(
                    offlineFallback = false,
                    fetchedAtEpochMs = now,
                    errorMessage = partialWarning,
                )
            }
        }

        private suspend fun syncNoticesResource(
            tenantId: String,
            bearer: String,
            now: Long,
            errors: MutableList<String>,
        ): Boolean {
            val resp = hubApi.listNotices(bearer)
            val body = resp.body()
            return if (resp.isSuccessful && body != null) {
                hubDao.replaceNoticesForTenant(tenantId, body.items.map { cacheNoticeDto(tenantId, it, now) })
                true
            } else {
                errors.add(ProblemDetailParser.parseMessage(json, resp))
                false
            }
        }

        private suspend fun syncDirectoryResource(
            tenantId: String,
            bearer: String,
            now: Long,
            errors: MutableList<String>,
        ): Boolean {
            val resp = hubApi.listDirectory(bearer)
            val body = resp.body()
            return if (resp.isSuccessful && body != null) {
                hubDao.replaceDirectoryForTenant(
                    tenantId,
                    body.items.map {
                        CachedDirectoryEntity(
                            id = it.id,
                            tenantId = it.tenantId,
                            name = it.name,
                            roleType = it.roleType,
                            contact = it.contact,
                            latitude = it.latitude,
                            longitude = it.longitude,
                            updatedAtIso = it.updatedAt,
                            fetchedAtEpochMs = now,
                        )
                    },
                )
                true
            } else {
                errors.add(ProblemDetailParser.parseMessage(json, resp))
                false
            }
        }

        private suspend fun syncWorksResource(
            tenantId: String,
            bearer: String,
            now: Long,
            errors: MutableList<String>,
        ): Boolean {
            val resp = hubApi.listWorks(bearer)
            val body = resp.body()
            return if (resp.isSuccessful && body != null) {
                hubDao.replaceWorksForTenant(
                    tenantId,
                    body.items.map {
                        CachedWorkEntity(
                            id = it.id,
                            tenantId = it.tenantId,
                            title = it.title,
                            status = it.status,
                            budgetText = it.budgetText,
                            latitude = it.latitude,
                            longitude = it.longitude,
                            updatedAtIso = it.updatedAt,
                            fetchedAtEpochMs = now,
                        )
                    },
                )
                true
            } else {
                errors.add(ProblemDetailParser.parseMessage(json, resp))
                false
            }
        }

        private suspend fun syncCharterAndFeeds(
            tenantId: String,
            bearer: String,
            forceRefresh: Boolean,
            now: Long,
            errors: MutableList<String>,
        ) {
            val charterResp = hubApi.getCharter(bearer)
            val charterDto = charterResp.body()
            if (charterResp.isSuccessful && charterDto != null) {
                hubDao.upsertFeed(
                    CachedFeedEntity(
                        tenantId = tenantId,
                        sourceType = SOURCE_CHARTER,
                        payloadJson = json.encodeToString(charterDto),
                        fetchedAtIso = charterDto.fetchedAt,
                        expiresAtIso = null,
                        stale = 0,
                        fetchedAtEpochMs = now,
                    ),
                )
            } else {
                errors.add(ProblemDetailParser.parseMessage(json, charterResp))
            }
            cacheFeedCall(tenantId, SOURCE_WEATHER, hubApi.getWeatherFeed(bearer, forceRefresh), now, errors)
            cacheFeedCall(tenantId, SOURCE_MANDI, hubApi.getMandiFeed(bearer, forceRefresh), now, errors)
            cacheFeedCall(tenantId, SOURCE_PORTAL, hubApi.getPortalsFeed(bearer, forceRefresh), now, errors)
        }

        private suspend fun cacheFeedCall(
            tenantId: String,
            sourceType: String,
            resp: retrofit2.Response<FeedCacheResponseDto>,
            now: Long,
            errors: MutableList<String>,
        ) {
            if (resp.isSuccessful) {
                cacheFeedResponse(tenantId, sourceType, resp.body(), now)
            } else {
                errors.add(ProblemDetailParser.parseMessage(json, resp))
            }
        }

        private suspend fun cacheFeedResponse(
            tenantId: String,
            sourceType: String,
            dto: FeedCacheResponseDto?,
            now: Long,
        ) {
            if (dto != null) {
                hubDao.upsertFeed(
                    CachedFeedEntity(
                        tenantId = tenantId,
                        sourceType = sourceType,
                        payloadJson = dto.payload.toString(),
                        fetchedAtIso = dto.fetchedAt,
                        expiresAtIso = dto.expiresAt,
                        stale = if (dto.stale) 1 else 0,
                        fetchedAtEpochMs = now,
                    ),
                )
            }
        }

        private suspend fun cacheNoticeDto(
            tenantId: String,
            dto: HubNoticeDto,
            fetchedAt: Long,
        ): CachedNoticeEntity {
            val existing = hubDao.getNoticeById(dto.id)
            val cachedAudioPath = resolveOrDownloadAudio(dto.audioAssetId, dto.audioUrl, existing?.localAudioPath)
            val expiresAtEpochMs = dto.expiresAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
            val resolvedTitleEn =
                dto.titleEn?.takeIf { it.isNotBlank() }
                    ?: dto.title.substringAfter(" / ", dto.title).trim()
            val resolvedTitleHi =
                dto.titleHi?.takeIf { it.isNotBlank() }
                    ?: if (" / " in dto.title) dto.title.substringBefore(" / ").trim() else ""
            val resolvedBodyEn = dto.bodyEn?.takeIf { it.isNotBlank() } ?: dto.body
            val resolvedBodyHi = dto.bodyHi?.takeIf { it.isNotBlank() }.orEmpty()
            return CachedNoticeEntity(
                id = dto.id,
                tenantId = tenantId,
                category = dto.category,
                title = resolvedTitleEn,
                body = resolvedBodyEn,
                audioAssetId = dto.audioAssetId,
                publishAtIso = dto.publishAt,
                expiresAtIso = dto.expiresAt,
                updatedAtIso = dto.updatedAt,
                tombstoned = 0,
                fetchedAtEpochMs = fetchedAt,
                expiresAtEpochMs = expiresAtEpochMs,
                localAudioPath = cachedAudioPath,
                titleHi = resolvedTitleHi,
                bodyHi = resolvedBodyHi,
            )
        }

        private suspend fun resolveOrDownloadAudio(
            audioAssetId: String?,
            audioUrl: String?,
            existingPath: String?,
        ): String? {
            val resolved: String? =
                when {
                    existingPath != null && File(existingPath).exists() -> existingPath
                    audioAssetId == null || audioUrl == null -> null
                    else -> downloadAudioToCache(audioAssetId, audioUrl)
                }
            return resolved
        }

        private suspend fun downloadAudioToCache(
            audioAssetId: String,
            audioUrl: String,
        ): String? {
            return withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.filesDir, "notice_audio").apply { mkdirs() }
                    val target = File(dir, "$audioAssetId.audio")
                    val req = Request.Builder().url(audioUrl).get().build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            resp.body?.byteStream()?.use { input ->
                                target.outputStream().use { output -> input.copyTo(output) }
                                target.absolutePath
                            }
                        } else {
                            null
                        }
                    }
                }.getOrNull()
            }
        }

        private suspend fun recordOfflineError(
            tenantId: String,
            existingCursor: SyncCursorEntity?,
            message: String,
        ): HubRefreshResult {
            deltaDao.upsertCursor(
                SyncCursorEntity(
                    tenantId = tenantId,
                    resource = CURSOR_RESOURCE_HUB,
                    cursor = existingCursor?.cursor,
                    lastFetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                    lastSyncError = message,
                ),
            )
            return HubRefreshResult(
                offlineFallback = true,
                fetchedAtEpochMs = existingCursor?.lastFetchedAtEpochMs,
                errorMessage = message,
            )
        }

        private fun decodeCharter(entity: CachedFeedEntity): CachedCharter? {
            return runCatching {
                val dto = json.decodeFromString<CharterResponseDto>(entity.payloadJson)
                CachedCharter(
                    tenantId = dto.tenantId,
                    services =
                        dto.services.map {
                            CharterService(
                                serviceName = it.serviceName,
                                department = it.department,
                                slaDays = it.slaDays,
                                feeText = it.feeText,
                                requiredDocs = it.requiredDocs,
                            )
                        },
                    fetchedAtIso = entity.fetchedAtIso,
                    fetchedAtEpochMs = entity.fetchedAtEpochMs,
                )
            }.getOrNull()
        }

        private fun decodeWeather(entity: CachedFeedEntity): WeatherFeedCard? {
            return runCatching {
                val dto = json.decodeFromString<WeatherPayloadDto>(entity.payloadJson)
                WeatherFeedCard(
                    station = dto.station,
                    temperatureC = dto.temperatureC,
                    humidityPct = dto.humidityPct,
                    rainfallMm = dto.rainfallMm,
                    forecast = dto.forecast,
                    forecastHi = dto.forecastHi,
                    source = dto.source,
                    fetchedAtIso = entity.fetchedAtIso,
                    fetchedAtEpochMs = entity.fetchedAtEpochMs,
                    stale = entity.stale == 1,
                )
            }.getOrNull()
        }

        private fun decodeMandi(entity: CachedFeedEntity): MandiFeedCard? {
            return runCatching {
                val dto = json.decodeFromString<MandiPayloadDto>(entity.payloadJson)
                MandiFeedCard(
                    market = dto.market,
                    state = dto.state,
                    unit = dto.unit,
                    commodities =
                        dto.commodities.map {
                            MandiPriceRow(
                                name = it.name,
                                nameHi = it.nameHi,
                                modalPrice = it.modalPrice,
                                minPrice = it.minPrice,
                                maxPrice = it.maxPrice,
                            )
                        },
                    source = dto.source,
                    fetchedAtIso = entity.fetchedAtIso,
                    fetchedAtEpochMs = entity.fetchedAtEpochMs,
                    stale = entity.stale == 1,
                )
            }.getOrNull()
        }

        private fun decodePortals(entity: CachedFeedEntity): PortalFeedCard? {
            return runCatching {
                val dto = json.decodeFromString<PortalPayloadDto>(entity.payloadJson)
                PortalFeedCard(
                    state = dto.state,
                    links =
                        dto.links.map {
                            PortalLinkItem(
                                id = it.id,
                                title = it.title,
                                titleHi = it.titleHi,
                                url = it.url,
                                category = it.category,
                                readOnly = it.readOnly,
                            )
                        },
                    fetchedAtIso = entity.fetchedAtIso,
                    fetchedAtEpochMs = entity.fetchedAtEpochMs,
                )
            }.getOrNull()
        }

        companion object {
            const val CURSOR_RESOURCE_HUB = "hub"
            const val SOURCE_CHARTER = "charter"
            const val SOURCE_WEATHER = "weather"
            const val SOURCE_MANDI = "mandi"
            const val SOURCE_PORTAL = "portal"
        }
    }
