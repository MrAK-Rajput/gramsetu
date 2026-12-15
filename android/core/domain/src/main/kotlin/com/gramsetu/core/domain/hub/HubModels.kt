package com.gramsetu.core.domain.hub

data class DirectoryItem(
    val id: String,
    val tenantId: String,
    val name: String,
    val roleType: String,
    val contact: String,
    val latitude: Double?,
    val longitude: Double?,
    val updatedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class PublicWorkItem(
    val id: String,
    val tenantId: String,
    val title: String,
    val status: String,
    val budgetText: String,
    val latitude: Double?,
    val longitude: Double?,
    val updatedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class CharterService(
    val serviceName: String,
    val department: String,
    val slaDays: Int,
    val feeText: String,
    val requiredDocs: List<String>,
)

data class CachedCharter(
    val tenantId: String,
    val services: List<CharterService>,
    val fetchedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class WeatherFeedCard(
    val station: String,
    val temperatureC: Double?,
    val humidityPct: Int?,
    val rainfallMm: Double?,
    val forecast: String,
    val forecastHi: String?,
    val source: String,
    val fetchedAtIso: String,
    val fetchedAtEpochMs: Long,
    val stale: Boolean,
)

data class MandiPriceRow(
    val name: String,
    val nameHi: String?,
    val modalPrice: Double,
    val minPrice: Double?,
    val maxPrice: Double?,
)

data class MandiFeedCard(
    val market: String,
    val state: String,
    val unit: String,
    val commodities: List<MandiPriceRow>,
    val source: String,
    val fetchedAtIso: String,
    val fetchedAtEpochMs: Long,
    val stale: Boolean,
)

data class PortalLinkItem(
    val id: String,
    val title: String,
    val titleHi: String?,
    val url: String,
    val category: String,
    val readOnly: Boolean,
)

data class PortalFeedCard(
    val state: String,
    val links: List<PortalLinkItem>,
    val fetchedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class HubRefreshResult(
    val offlineFallback: Boolean,
    val fetchedAtEpochMs: Long?,
    val errorMessage: String? = null,
)
