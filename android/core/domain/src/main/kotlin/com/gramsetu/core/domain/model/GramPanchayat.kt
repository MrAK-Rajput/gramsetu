package com.gramsetu.core.domain.model

data class TenantBoundingBox(
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
) {
    fun contains(
        latitude: Double,
        longitude: Double,
        toleranceDeg: Double = DEFAULT_BOUNDARY_TOLERANCE_DEG,
    ): Boolean {
        return latitude in (minLat - toleranceDeg)..(maxLat + toleranceDeg) &&
            longitude in (minLon - toleranceDeg)..(maxLon + toleranceDeg)
    }

    companion object {
        const val DEFAULT_BOUNDARY_TOLERANCE_DEG = 0.005
    }
}

data class GramPanchayat(
    val id: String,
    val name: String,
    val district: String,
    val state: String,
    val languages: List<String>,
    val bbox: TenantBoundingBox? = null,
)
