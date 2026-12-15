package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.hub.CachedCharter
import com.gramsetu.core.domain.hub.DirectoryItem
import com.gramsetu.core.domain.hub.HubRefreshResult
import com.gramsetu.core.domain.hub.MandiFeedCard
import com.gramsetu.core.domain.hub.PortalFeedCard
import com.gramsetu.core.domain.hub.PublicWorkItem
import com.gramsetu.core.domain.hub.WeatherFeedCard
import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.FreshnessRecord
import kotlinx.coroutines.flow.Flow

interface HubRepository {
    fun observeActiveNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Flow<List<CachedNotice>>

    fun observeDirectory(tenantId: String): Flow<List<DirectoryItem>>

    fun observeWorks(tenantId: String): Flow<List<PublicWorkItem>>

    fun observeCharter(tenantId: String): Flow<CachedCharter?>

    fun observeWeather(tenantId: String): Flow<WeatherFeedCard?>

    fun observeMandi(tenantId: String): Flow<MandiFeedCard?>

    fun observePortals(tenantId: String): Flow<PortalFeedCard?>

    fun observeHubFreshness(tenantId: String): Flow<FreshnessRecord?>

    suspend fun purgeExpiredNotices(
        tenantId: String,
        nowEpochMs: Long,
    ): Int

    suspend fun refreshHub(
        tenantId: String,
        forceRefresh: Boolean = false,
    ): HubRefreshResult
}
