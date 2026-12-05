package com.example.chatagent.feature.map.domain

import com.example.chatagent.feature.history.data.RouteSpeedRegimes
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.coordinates
import com.example.chatagent.feature.history.domain.displaySpeedSegments

/** Keep only the geometry belonging to the selected walking or nonwalking sections. */
internal fun speedFilteredRoutes(records: List<HistoryItem>, regime: String,
                                 selectedRecordIds: Set<String>? = null): List<HistoryItem> {
    val selected = records.filter { selectedRecordIds == null || it.id in selectedRecordIds }
    if (regime == "all") return selected
    val wanted = if (regime == "slow_medium") "slow" else "fast"
    val inferred = RouteSpeedRegimes.classify(selected)
    return selected.flatMap { record ->
        val sections = record.subRoutes.ifEmpty {
            inferred[record.id] ?: record.displaySpeedSegments()
        }
        sections.filter { it.speedRegime == wanted || (wanted == "fast" && it.speedRegime == "medium") }
            .mapNotNull { section ->
                section.coordinates(record.routePoints).takeIf { it.size >= 2 }
                    ?.let { record.copy(routePoints = it) }
            }
    }
}
