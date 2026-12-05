package com.example.chatagent.feature.walking.data

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.google.android.gms.maps.model.LatLng

/** Address-only repair shares the same representative point as normal walk completion. */
internal object WalkRecordAddress {
    private val coordinateFallback = Regex("^위도 -?\\d+(?:\\.\\d+)?, 경도 -?\\d+(?:\\.\\d+)?$")

    fun needsRepair(record: HistoryItem): Boolean {
        val address = record.locationAddress.trim()
        return record.isWalkRecord && (
            address.isBlank() || address == "복구한 산책 기록" || address == "산책 기록" ||
                coordinateFallback.matches(address)
            )
    }

    fun position(record: HistoryItem): LatLng? {
        val saved = record.latitude?.let { latitude ->
            record.longitude?.let { longitude ->
                if (valid(latitude, longitude)) LatLng(latitude, longitude) else null
            }
        }
        if (record.photoPath != null && saved != null) return saved
        val route = record.routePoints.filter { valid(it.latitude, it.longitude) }
        return LocationCaptureHelper.calculateRouteMidpoint(route) ?: saved
    }

    fun applyResolved(
        before: HistoryItem,
        latest: HistoryItem,
        position: LatLng?,
        address: String?
    ): HistoryItem {
        if (position == null || address.isNullOrBlank()) return latest
        // The geocoder is asynchronous: preserve manual edits and results for a changed route/photo.
        if (latest.locationAddress != before.locationAddress || latest.routePoints != before.routePoints ||
            latest.photoPath != before.photoPath || latest.latitude != before.latitude ||
            latest.longitude != before.longitude) return latest
        return latest.copy(locationAddress = address, latitude = position.latitude, longitude = position.longitude)
    }

    private fun valid(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0
}
