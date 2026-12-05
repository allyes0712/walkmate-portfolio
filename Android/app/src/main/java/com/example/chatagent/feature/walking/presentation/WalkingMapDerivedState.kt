package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.feature.walking.presentation.WalkingMapDerivedData
import com.example.chatagent.feature.walking.presentation.rememberWalkingMapDerivedData
import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.feature.history.presentation.map.route.RouteDensityAnalyzer
import com.example.chatagent.platform.map.route.RoutePlantLayout
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.platform.map.model.HistoryIrregularCellPrototype
import com.example.chatagent.platform.map.model.HistoryMapPoint
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell
import com.example.chatagent.feature.history.presentation.map.util.mapHistoryPointsByRouteOverlap
import com.example.chatagent.feature.history.presentation.map.util.mapHistoryPlantPointsPerRecord
import com.example.chatagent.feature.history.presentation.map.util.getRecordColor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class WalkingMapDerivedData(
    val allPastWalkRecords: List<HistoryItem>,
    val roadDensitySegments: List<com.example.chatagent.platform.map.route.DensityRoadSegment>,
    val historyMapPoints: List<HistoryMapPoint>,
    val historyCells: List<MapCell>,
    val paintedHistoryCells: List<PaintedMapCell>,
    val mapLibreHistoryPoints: List<MapLibreHistoryPoint>,
    val mapLibreClusterPoints: List<MapLibreHistoryPoint>,
    val routePlantPoints: List<MapLibreHistoryPoint>,
    val selectedPointIds: Set<String>,
    val selectedRoutes: List<com.example.chatagent.platform.map.route.SelectedHistoryRoute>
)

@Composable
internal fun rememberWalkingMapDerivedData(
    historyRecords: List<HistoryItem>,
    selectedCluster: HistoryCluster?,
    selectedRecordId: String?,
    themeColor: Color
): WalkingMapDerivedData {
    val allPastWalkRecords = remember(historyRecords) {
        historyRecords.filter { it.routePoints.size >= 2 }
    }

    val baseRoadDensitySegments = remember(
        allPastWalkRecords,
        themeColor
    ) {
        RouteDensityAnalyzer.analyzeRoadSegments(
            records = allPastWalkRecords,
            selectedRecordIds = emptySet(),
            defaultThemeColor = themeColor
        )
    }
    val selectedRouteRecordIds = remember(historyRecords, selectedCluster, selectedRecordId) {
        resolveSelectedRouteRecords(
            historyRecords = historyRecords,
            selectedCluster = selectedCluster,
            selectedRecordId = selectedRecordId
        ).map { it.id }.toSet()
    }
    val roadDensitySegments = remember(baseRoadDensitySegments, selectedRouteRecordIds) {
        baseRoadDensitySegments.map { segment ->
            segment.copy(isSelected = segment.recordId in selectedRouteRecordIds)
        }
    }

    val historyMapPoints = remember(historyRecords) {
        historyRecords.mapNotNull { record ->
            // Saved walk coordinates use the photo's capture position when a photo exists.
            if (record.photoPath.isNullOrBlank()) return@mapNotNull null
            val latitude = record.latitude
            val longitude = record.longitude
            val accentColor = record.accentColorHex?.let { hex ->
                runCatching {
                    android.graphics.Color.parseColor(
                        if (hex.startsWith("#")) hex else "#$hex"
                    )
                }.getOrNull()
            }

            if (
                latitude == null ||
                longitude == null ||
                latitude !in -90.0..90.0 ||
                longitude !in -180.0..180.0 ||
                accentColor == null
            ) {
                null
            } else {
                HistoryMapPoint(
                    id = record.id,
                    timestamp = record.timestamp,
                    position = LatLng(latitude, longitude),
                    color = accentColor
                )
            }
        }
    }

    val historyTerritory by produceState(
        initialValue = Pair(
            emptyList<MapCell>(),
            emptyList<PaintedMapCell>()
        ),
        key1 = historyMapPoints
    ) {
        value = withContext(Dispatchers.Default) {
            val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(
                historyMapPoints.map { it.position }
            )
            cells to HistoryIrregularCellPrototype.resolvePaintedCells(
                historyMapPoints,
                cells
            )
        }
    }

    val mapLibreDefaultPointColor = themeColor.toArgb()

    val mapLibreHistoryPoints = remember(
        historyRecords,
        mapLibreDefaultPointColor
    ) {
        mapHistoryPointsByRouteOverlap(
            historyRecords,
            Color(mapLibreDefaultPointColor)
        )
    }

    val mapLibreClusterPoints = mapLibreHistoryPoints

    val routePlantPoints = remember(
        historyRecords,
        mapLibreClusterPoints,
        mapLibreDefaultPointColor
    ) {
        RoutePlantLayout.build(
            mapHistoryPlantPointsPerRecord(
                records = historyRecords,
                routeMarkers = mapLibreClusterPoints,
                defaultThemeColor = Color(mapLibreDefaultPointColor)
            )
        )
    }

    val selectedPointIds = remember(selectedCluster) {
        selectedCluster?.let { cluster ->
            cluster.records.map { it.id }.toSet() + cluster.id
        } ?: emptySet()
    }

    val selectedRoutes = remember(
        historyRecords,
        selectedCluster,
        selectedRecordId,
        themeColor
    ) {
        val candidates = resolveSelectedRouteRecords(
            historyRecords = historyRecords,
            selectedCluster = selectedCluster,
            selectedRecordId = selectedRecordId
        )

        candidates.filter { it.routePoints.isNotEmpty() }.map { record ->
            com.example.chatagent.platform.map.route.SelectedHistoryRoute(
                record.id,
                record.routePoints,
                getRecordColor(record, themeColor).toArgb(),
                record.routeMemos
            )
        }
    }

    return WalkingMapDerivedData(
        allPastWalkRecords = allPastWalkRecords,
        roadDensitySegments = roadDensitySegments,
        historyMapPoints = historyMapPoints,
        historyCells = historyTerritory.first,
        paintedHistoryCells = historyTerritory.second,
        mapLibreHistoryPoints = mapLibreHistoryPoints,
        mapLibreClusterPoints = mapLibreClusterPoints,
        routePlantPoints = routePlantPoints,
        selectedPointIds = selectedPointIds,
        selectedRoutes = selectedRoutes
    )
}

/**
 * A photo or memo card can share a place with a walk while having no route of
 * its own. In that case, keep the card selected but highlight the walk routes
 * from the same geographic History cluster.
 */
internal fun resolveSelectedRouteRecords(
    historyRecords: List<HistoryItem>,
    selectedCluster: HistoryCluster?,
    selectedRecordId: String?
): List<HistoryItem> {
    if (selectedCluster == null) return emptyList()
    if (selectedRecordId == null) {
        return selectedCluster.records.filter { it.routePoints.size >= 2 }
    }

    val exactRecord = historyRecords.firstOrNull { it.id == selectedRecordId }
    if (exactRecord != null && exactRecord.routePoints.size >= 2) {
        return listOf(exactRecord)
    }
    return selectedCluster.records.filter { it.routePoints.size >= 2 }
}
