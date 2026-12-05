package com.example.chatagent.feature.history.domain.stay

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

data class SavedRouteMemo(val recordId: String, val memo: RouteMemo) {
    val position: LatLng get() = LatLng(memo.latitude, memo.longitude)
}

data class SavedRouteMemoGroup(val entries: List<SavedRouteMemo>) {
    val position: LatLng get() = entries.first().position
}

/** Saved footprints share one fixed 50m anchor, while each record keeps its own memo. */
object SavedRouteMemoGroups {
    fun group(entries: List<SavedRouteMemo>): List<SavedRouteMemoGroup> {
        val groups = mutableListOf<MutableList<SavedRouteMemo>>()
        entries.distinctBy { it.recordId to it.memo.id }
            .sortedWith(compareBy({ it.memo.createdAt }, { it.recordId }, { it.memo.id }))
            .forEach { entry ->
                val nearest = groups.map { it to distanceMeters(entry.position, it.first().position) }
                    .filter { it.second <= 50.0 }.minByOrNull { it.second }?.first
                if (nearest == null) groups.add(mutableListOf(entry)) else nearest.add(entry)
            }
        return groups.map { SavedRouteMemoGroup(it.toList()) }
    }

    fun updateText(record: HistoryItem, targets: List<SavedRouteMemo>, text: String): HistoryItem {
        val ids = targets.filter { it.recordId == record.id }.map { it.memo.id }.toSet()
        check(record.routeMemos.map { it.id }.toSet().containsAll(ids)) { "메모가 삭제되었습니다." }
        return record.copy(routeMemos = record.routeMemos.map { if (it.id in ids) it.copy(text = text) else it })
    }

    fun delete(record: HistoryItem, targets: List<SavedRouteMemo>): HistoryItem {
        val ids = targets.filter { it.recordId == record.id }.map { it.memo.id }.toSet()
        return record.copy(routeMemos = record.routeMemos.filterNot { it.id in ids })
    }

    private fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat = Math.toRadians(b.latitude - a.latitude)
        val lon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
            cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
        return 2 * 6371008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
