package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

@Serializable
data class HubNoticeDto(
    val id: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val category: String,
    val title: String,
    val body: String,
    @SerialName("title_en")
    val titleEn: String? = null,
    @SerialName("title_hi")
    val titleHi: String? = null,
    @SerialName("body_en")
    val bodyEn: String? = null,
    @SerialName("body_hi")
    val bodyHi: String? = null,
    @SerialName("audio_asset_id")
    val audioAssetId: String? = null,
    @SerialName("audio_url")
    val audioUrl: String? = null,
    @SerialName("publish_at")
    val publishAt: String,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    val status: String,
    @SerialName("updated_at")
    val updatedAt: String,
)

@Serializable
data class HubNoticeListDto(
    val items: List<HubNoticeDto>,
    @SerialName("server_time")
    val serverTime: String,
)

@Serializable
data class HubDirectoryEntryDto(
    val id: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val name: String,
    @SerialName("role_type")
    val roleType: String,
    val contact: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("updated_at")
    val updatedAt: String,
)

@Serializable
data class HubDirectoryListDto(
    val items: List<HubDirectoryEntryDto>,
    @SerialName("server_time")
    val serverTime: String,
)

@Serializable
data class HubWorkDto(
    val id: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val title: String,
    val status: String,
    @SerialName("budget_text")
    val budgetText: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("updated_at")
    val updatedAt: String,
)

@Serializable
data class HubWorkListDto(
    val items: List<HubWorkDto>,
    @SerialName("server_time")
    val serverTime: String,
)

@Serializable
data class CharterServiceDto(
    @SerialName("service_name")
    val serviceName: String,
    val department: String,
    @SerialName("sla_days")
    val slaDays: Int,
    @SerialName("fee_text")
    val feeText: String,
    @SerialName("required_docs")
    val requiredDocs: List<String>,
)

@Serializable
data class CharterResponseDto(
    @SerialName("tenant_id")
    val tenantId: String,
    val services: List<CharterServiceDto>,
    @SerialName("fetched_at")
    val fetchedAt: String,
)

@Serializable
data class FeedCacheResponseDto(
    @SerialName("tenant_id")
    val tenantId: String,
    @SerialName("source_type")
    val sourceType: String,
    val payload: JsonObject,
    @SerialName("fetched_at")
    val fetchedAt: String,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    val stale: Boolean = false,
)

@Serializable
data class WeatherPayloadDto(
    val station: String = "",
    @SerialName("temperature_c")
    val temperatureC: Double? = null,
    @SerialName("humidity_pct")
    val humidityPct: Int? = null,
    @SerialName("rainfall_mm")
    val rainfallMm: Double? = null,
    val forecast: String = "",
    @SerialName("forecast_hi")
    val forecastHi: String? = null,
    val source: String = "",
)

@Serializable
data class MandiCommodityDto(
    val name: String,
    @SerialName("name_hi")
    val nameHi: String? = null,
    @SerialName("modal_price")
    val modalPrice: Double,
    @SerialName("min_price")
    val minPrice: Double? = null,
    @SerialName("max_price")
    val maxPrice: Double? = null,
)

@Serializable
data class MandiPayloadDto(
    val market: String = "",
    val state: String = "",
    val unit: String = "INR/Quintal",
    val commodities: List<MandiCommodityDto> = emptyList(),
    val source: String = "",
)

@Serializable
data class PortalLinkDto(
    val id: String,
    val title: String,
    @SerialName("title_hi")
    val titleHi: String? = null,
    val url: String,
    val category: String,
    @SerialName("read_only")
    val readOnly: Boolean = true,
)

@Serializable
data class PortalPayloadDto(
    val state: String = "",
    val links: List<PortalLinkDto> = emptyList(),
)

interface PanchayatHubApi {
    @POST("v1/auth/guest")
    suspend fun issueGuestToken(
        @Body body: GuestTokenRequestDto,
    ): Response<GuestTokenResponseDto>

    @GET("v1/notices")
    suspend fun listNotices(
        @Header("Authorization") bearerToken: String,
    ): Response<HubNoticeListDto>

    @GET("v1/directory")
    suspend fun listDirectory(
        @Header("Authorization") bearerToken: String,
    ): Response<HubDirectoryListDto>

    @GET("v1/works")
    suspend fun listWorks(
        @Header("Authorization") bearerToken: String,
    ): Response<HubWorkListDto>

    @GET("v1/charter")
    suspend fun getCharter(
        @Header("Authorization") bearerToken: String,
    ): Response<CharterResponseDto>

    @GET("v1/feeds/weather")
    suspend fun getWeatherFeed(
        @Header("Authorization") bearerToken: String,
        @Query("refresh") refresh: Boolean = false,
    ): Response<FeedCacheResponseDto>

    @GET("v1/feeds/mandi")
    suspend fun getMandiFeed(
        @Header("Authorization") bearerToken: String,
        @Query("refresh") refresh: Boolean = false,
    ): Response<FeedCacheResponseDto>

    @GET("v1/feeds/portals")
    suspend fun getPortalsFeed(
        @Header("Authorization") bearerToken: String,
        @Query("refresh") refresh: Boolean = false,
    ): Response<FeedCacheResponseDto>
}
