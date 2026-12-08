package com.gramsetu.core.domain.model

/**
 * Gram Panchayat tenant metadata for onboarding and tenant-scoped API calls.
 */
data class GramPanchayat(
    val id: String,
    val name: String,
    val district: String,
    val state: String,
    val languages: List<String>,
)
