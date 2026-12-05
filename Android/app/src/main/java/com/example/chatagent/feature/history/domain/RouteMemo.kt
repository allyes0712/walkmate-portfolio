package com.example.chatagent.feature.history.domain

import java.util.UUID
import java.util.Locale

/** A user's observation at a coordinate on a saved route. */
data class RouteMemo(
    val id: String = UUID.randomUUID().toString(),
    val latitude: Double,
    val longitude: Double,
    val text: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    init {
        require(latitude.isFinite() && latitude in -90.0..90.0)
        require(longitude.isFinite() && longitude in -180.0..180.0)
        require(text.isNotBlank())
        require(id.isNotBlank())
    }

    val coordinateLabel: String
        get() = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
}
