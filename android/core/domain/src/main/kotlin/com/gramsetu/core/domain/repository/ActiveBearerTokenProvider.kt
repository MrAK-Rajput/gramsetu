package com.gramsetu.core.domain.repository

interface ActiveBearerTokenProvider {
    suspend fun getActiveBearerToken(): String?
}
