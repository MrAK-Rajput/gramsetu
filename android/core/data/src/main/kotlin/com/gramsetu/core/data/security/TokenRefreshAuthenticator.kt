package com.gramsetu.core.data.security

import com.gramsetu.core.data.local.GuestModeStateStore
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.remote.RefreshRequestDto
import com.gramsetu.core.data.remote.TokenResponseDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Automatically rotates expired JWT access tokens via `POST /v1/auth/refresh` on HTTP 401.
 * Uses a standalone HTTP call so concurrent 401 responses serialize safely without loop recursion.
 */
@Singleton
class TokenRefreshAuthenticator
    @Inject
    constructor(
        @Named("apiBaseUrl") private val baseUrl: String,
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
        private val json: Json,
        private val guestModeStateStore: GuestModeStateStore,
    ) : Authenticator {
        private val refreshLock = Any()
        private val refreshClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        override fun authenticate(
            route: Route?,
            response: Response,
        ): Request? {
            val path = response.request.url.encodedPath
            if (isAuthEndpoint(path) || responseCount(response) >= MAX_AUTH_RETRIES) {
                return null
            }
            return synchronized(refreshLock) {
                runBlocking {
                    if (guestModeStateStore.isGuestActive()) {
                        return@runBlocking null
                    }
                    refreshAndRebuildRequest(response.request)
                }
            }
        }

        private suspend fun refreshAndRebuildRequest(original: Request): Request? {
            val active = profileDao.getActive()
            val stored = active?.let { tokenStore.getTokens(it.id) }
            val requestAuth = original.header("Authorization")
            return when {
                active == null || stored == null -> null
                requestAuth != null && requestAuth != "Bearer ${stored.accessToken}" ->
                    original.newBuilder().header("Authorization", "Bearer ${stored.accessToken}").build()
                stored.refreshToken == null -> null
                else -> {
                    val refreshed = executeRefreshCall(stored.refreshToken)
                    if (refreshed != null) {
                        tokenStore.saveTokens(
                            profileId = active.id,
                            accessToken = refreshed.accessToken,
                            refreshToken = refreshed.refreshToken ?: stored.refreshToken,
                        )
                        original.newBuilder().header("Authorization", "Bearer ${refreshed.accessToken}").build()
                    } else {
                        null
                    }
                }
            }
        }

        private fun executeRefreshCall(refreshToken: String): TokenResponseDto? {
            val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            val payload = json.encodeToString(RefreshRequestDto(refreshToken = refreshToken))
            val req =
                Request.Builder()
                    .url("${normalized}v1/auth/refresh")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
            return try {
                refreshClient.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful || raw.isNullOrBlank()) {
                        null
                    } else {
                        json.decodeFromString<TokenResponseDto>(raw)
                    }
                }
            } catch (_: IOException) {
                null
            } catch (_: SerializationException) {
                null
            }
        }

        private fun isAuthEndpoint(path: String): Boolean {
            return path.contains("v1/auth/refresh") ||
                path.contains("v1/auth/login") ||
                path.contains("v1/auth/register") ||
                path.contains("v1/auth/guest")
        }

        private fun responseCount(response: Response): Int {
            var count = 1
            var prior = response.priorResponse
            while (prior != null) {
                count += 1
                prior = prior.priorResponse
            }
            return count
        }

        private companion object {
            const val MAX_AUTH_RETRIES = 2
        }
    }
