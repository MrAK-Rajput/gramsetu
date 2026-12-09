package com.gramsetu.core.data.security

import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomActiveBearerTokenProvider
    @Inject
    constructor(
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
    ) : ActiveBearerTokenProvider {
        override suspend fun getActiveBearerToken(): String? {
            val profile = profileDao.getActive() ?: return null
            return tokenStore.getTokens(profile.id)?.accessToken?.let { "Bearer $it" }
        }
    }
