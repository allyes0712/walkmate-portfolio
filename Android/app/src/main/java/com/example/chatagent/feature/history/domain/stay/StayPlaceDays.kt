package com.example.chatagent.feature.history.domain.stay

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class StayPlaceDay(val date: LocalDate, val visits: List<StayPlaceVisit>) {
    val observedSeconds: Double = unionSeconds(visits)
}

/** Split at local midnight, then combine overlapping observed time within each day. */
fun StayPlaceGroup.days(zone: ZoneId = ZoneId.systemDefault()): List<StayPlaceDay> {
    val byDate = sortedMapOf<LocalDate, MutableList<StayPlaceVisit>>()
    for (visit in visits) {
        var start = visit.startEpochMs
        while (start < visit.endEpochMs) {
            val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            val midnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = minOf(midnight, visit.endEpochMs)
            byDate.getOrPut(date) { mutableListOf() }.add(visit.copy(startEpochMs = start, endEpochMs = end))
            start = end
        }
    }
    return byDate.entries.reversed().map { StayPlaceDay(it.key, it.value) }
}

/** One original stay coordinate per record participating in this place group. */
data class StayPlaceMemoTarget(val recordId: String, val position: com.google.android.gms.maps.model.LatLng)

fun StayPlaceGroup.memoTargets(): List<StayPlaceMemoTarget> = members
    .map { StayPlaceMemoTarget(it.recordId, it.position) }
    .distinctBy { it.recordId }
