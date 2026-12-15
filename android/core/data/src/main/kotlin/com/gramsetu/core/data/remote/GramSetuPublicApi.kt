package com.gramsetu.core.data.remote

import com.gramsetu.core.domain.model.GramPanchayat
import com.gramsetu.core.domain.model.TenantBoundingBox
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET

@Serializable
data class TenantBoundingBoxDto(
    @SerialName("min_lat")
    val minLat: Double,
    @SerialName("max_lat")
    val maxLat: Double,
    @SerialName("min_lon")
    val minLon: Double,
    @SerialName("max_lon")
    val maxLon: Double,
) {
    fun toDomain(): TenantBoundingBox =
        TenantBoundingBox(
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
        )
}

@Serializable
data class TenantDto(
    val id: String,
    val name: String,
    val district: String,
    val state: String,
    val languages: List<String>,
    val bbox: TenantBoundingBoxDto? = null,
) {
    fun toDomain(): GramPanchayat =
        GramPanchayat(
            id = id,
            name = name,
            district = district,
            state = state,
            languages = languages,
            bbox = bbox?.toDomain(),
        )
}

@Serializable
data class HealthDto(val status: String)

interface GramSetuPublicApi {
    @GET("v1/healthz")
    suspend fun healthz(): HealthDto

    @GET("v1/tenants")
    suspend fun listTenants(): List<TenantDto>
}
