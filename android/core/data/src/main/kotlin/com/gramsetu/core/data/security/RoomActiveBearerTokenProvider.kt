package com.gramsetu.core.data.security

import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.remote.DeltaSyncApi
import com.gramsetu.core.data.remote.GuestTokenRequestDto
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import com.gramsetu.core.domain.repository.OnboardingRepository
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomActiveBearerTokenProvider
    @Inject
    constructor(
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
        private val deltaSyncApi: DeltaSyncApi,
        private val onboardingRepository: OnboardingRepository,
    ) : ActiveBearerTokenProvider {
        override suspend fun getActiveBearerToken(): String? {
            val profile = profileDao.getActive()
            val storedToken = profile?.let { tokenStore.getTokens(it.id)?.accessToken }
            if (storedToken != null) {
                return "Bearer $storedToken"
            }
            val tenantId =
                profile?.tenantId
                    ?: onboardingRepository.preferences.first().selectedTenantId
                    ?: DEFAULT_TENANT_ID
            return try {
                val resp = deltaSyncApi.issueGuestToken(GuestTokenRequestDto(tenantId))
                resp.body()?.takeIf { resp.isSuccessful }?.accessToken?.let { "Bearer $it" }
            } catch (_: IOException) {
                null
            }
        }

        private companion object {
            const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        }
    }
