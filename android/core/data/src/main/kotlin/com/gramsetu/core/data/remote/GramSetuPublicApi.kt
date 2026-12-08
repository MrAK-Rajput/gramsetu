package com.gramsetu.core.data.remote

import com.gramsetu.core.domain.model.GramPanchayat
import kotlinx.serialization.Serializable
import retrofit2.http.GET

@Serializable
data class TenantDto(
    val id: String,
    val name: String,
    val district: String,
    val state: String,
    val languages: List<String>,
) {
    fun toDomain(): GramPanchayat =
        GramPanchayat(
            id = id,
            name = name,
            district = district,
            state = state,
            languages = languages,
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
