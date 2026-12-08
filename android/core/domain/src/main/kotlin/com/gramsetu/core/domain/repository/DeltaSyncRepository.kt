package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.sync.CachedNotice
import com.gramsetu.core.domain.sync.DeltaSyncOutcome
import com.gramsetu.core.domain.sync.FreshnessRecord
import kotlinx.coroutines.flow.Flow

interface DeltaSyncRepository {
    fun observeNotices(tenantId: String): Flow<List<CachedNotice>>

    fun observeFreshness(
        tenantId: String,
        resource: String,
    ): Flow<FreshnessRecord?>

    suspend fun syncNotices(
        tenantId: String,
        bearerToken: String? = null,
    ): DeltaSyncOutcome
}
