package com.gramsetu.core.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

@Serializable
data class RegisterRequestDto(
    @SerialName("tenant_id")
    val tenantId: String,
    val username: String,
    val pin: String,
    @SerialName("display_name")
    val displayName: String,
    val language: String,
    val ward: String? = null,
    val phone: String? = null,
)

@Serializable
data class LoginRequestDto(
    @SerialName("tenant_id")
    val tenantId: String,
    val username: String,
    val pin: String,
)

@Serializable
data class RefreshRequestDto(
    @SerialName("refresh_token")
    val refreshToken: String,
)

@Serializable
data class TokenResponseDto(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String? = null,
    @SerialName("token_type")
    val tokenType: String = "bearer",
    @SerialName("expires_in")
    val expiresIn: Int = 900,
    val role: String,
    @SerialName("tenant_id")
    val tenantId: String,
)

@Serializable
data class MeResponseDto(
    @SerialName("user_id")
    val userId: String,
    @SerialName("tenant_id")
    val tenantId: String,
    val username: String,
    @SerialName("display_name")
    val displayName: String,
    val language: String,
    val ward: String? = null,
    val role: String,
    val status: String,
)

@Serializable
data class MeUpdateRequestDto(
    @SerialName("display_name")
    val displayName: String? = null,
    val language: String? = null,
    val ward: String? = null,
)

@Serializable
data class AccountErasureResponseDto(
    val status: String,
    @SerialName("user_id")
    val userId: String,
)

@Serializable
data class ConsentWithdrawalRequestDto(
    val reason: String? = null,
)

@Serializable
data class ConsentWithdrawalResponseDto(
    val status: String,
    @SerialName("consent_id")
    val consentId: String,
)

interface AuthApi {
    @POST("v1/auth/register")
    suspend fun register(
        @Body body: RegisterRequestDto,
    ): Response<TokenResponseDto>

    @POST("v1/auth/login")
    suspend fun login(
        @Body body: LoginRequestDto,
    ): Response<TokenResponseDto>

    @POST("v1/auth/refresh")
    suspend fun refresh(
        @Body body: RefreshRequestDto,
    ): Response<TokenResponseDto>

    @GET("v1/me")
    suspend fun getMe(
        @Header("Authorization") bearerToken: String,
    ): Response<MeResponseDto>

    @PATCH("v1/me")
    suspend fun updateMe(
        @Header("Authorization") bearerToken: String,
        @Body body: MeUpdateRequestDto,
    ): Response<MeResponseDto>

    @DELETE("v1/me")
    suspend fun deleteMe(
        @Header("Authorization") bearerToken: String,
    ): Response<AccountErasureResponseDto>

    @POST("v1/consent/{consentId}/withdraw")
    suspend fun withdrawConsent(
        @Header("Authorization") bearerToken: String,
        @Path("consentId") consentId: String,
        @Body body: ConsentWithdrawalRequestDto,
    ): Response<ConsentWithdrawalResponseDto>
}
