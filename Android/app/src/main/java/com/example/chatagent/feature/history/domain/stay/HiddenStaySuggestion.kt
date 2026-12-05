package com.example.chatagent.feature.history.domain.stay

import com.google.android.gms.maps.model.LatLng
import java.util.UUID

/** A dismissal covers this exact set of observed suggestions, never future visits nearby. */
data class HiddenStaySuggestion(
    val id: String = UUID.randomUUID().toString(),
    val pointKeys: Set<String>,
    val recordIds: Set<String>,
    val position: LatLng,
    val reason: String,
    val hiddenAt: Long = System.currentTimeMillis()
) {
    init { require(reason.isNotBlank()); require(pointKeys.isNotEmpty()) }
}

fun StayPlaceSuggestion.dismissalKey(): String =
    "$id:${position.latitude.toBits()}:${position.longitude.toBits()}:" +
        visits.joinToString(";") { "${it.startEpochMs}-${it.endEpochMs}" }

fun StayPlaceSuggestion.isHiddenBy(hidden: List<HiddenStaySuggestion>): Boolean =
    hidden.any { dismissalKey() in it.pointKeys }
