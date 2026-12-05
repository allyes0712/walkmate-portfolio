package com.example.chatagent.feature.history.presentation.map.route

import androidx.compose.ui.graphics.Color
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.util.getRecordColor
import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot

import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.route.RoadDensityTier

object RouteDensityAnalyzer {
    private const val CELL_SIZE_DEG = 0.00025
    private const val BUFFER_THRESHOLD_METERS = 20.0

    fun analyzeRoadSegments(
        records: List<HistoryItem>,
        selectedRecordId: String?,
        defaultThemeColor: Color
    ): List<DensityRoadSegment> = analyzeRoadSegments(
        records = records,
        selectedRecordIds = selectedRecordId?.let(::setOf).orEmpty(),
        defaultThemeColor = defaultThemeColor
    )

    fun analyzeRoadSegments(
        records: List<HistoryItem>,
        selectedRecordIds: Set<String> = emptySet(),
        defaultThemeColor: Color
    ): List<DensityRoadSegment> {
        val validRecords = records.filter { it.routePoints.size >= 2 }
        if (validRecords.isEmpty()) return emptyList()

        val grid = mutableMapOf<Pair<Int, Int>, MutableList<Pair<String, LatLng>>>()
        validRecords.forEach { record ->
            record.routePoints.forEach { point ->
                grid.getOrPut(toGridCell(point.latitude, point.longitude)) { mutableListOf() }
                    .add(record.id to point)
            }
        }

        val result = mutableListOf<DensityRoadSegment>()
        validRecords.forEach { record ->
            val tiers = record.routePoints.map { point ->
                val cell = toGridCell(point.latitude, point.longitude)
                val nearbyWalkIds = mutableSetOf(record.id)
                for (dx in -1..1) for (dy in -1..1) {
                    grid[cell.first + dx to cell.second + dy].orEmpty().forEach { (otherId, otherPoint) ->
                        if (otherId !in nearbyWalkIds &&
                            fastDistanceMeters(point, otherPoint) <= BUFFER_THRESHOLD_METERS
                        ) {
                            nearbyWalkIds += otherId
                        }
                    }
                }
                tierForPassCount(nearbyWalkIds.size)
            }.let(::smoothTiers)

            var start = 0
            while (start < record.routePoints.lastIndex) {
                val tier = tiers[start]
                var end = start + 1
                while (end < tiers.size && tiers[end] == tier) end++
                val sliceEnd = if (end < record.routePoints.size) end + 1 else end
                val points = record.routePoints.subList(start, sliceEnd)
                if (points.size >= 2) {
                    result += DensityRoadSegment(
                        recordId = record.id,
                        points = points,
                        tier = tier,
                        color = getRecordColor(record, defaultThemeColor),
                        isSelected = record.id in selectedRecordIds
                    )
                }
                start = end
            }
        }

        return result.sortedWith(
            compareBy<DensityRoadSegment> { it.tier.ordinal }.thenBy { it.isSelected }
        )
    }

    private fun tierForPassCount(passCount: Int): RoadDensityTier = when {
        passCount >= RoadDensityTier.AVENUE.minPassCount -> RoadDensityTier.AVENUE
        passCount >= RoadDensityTier.STREET.minPassCount -> RoadDensityTier.STREET
        passCount >= RoadDensityTier.WALKWAY.minPassCount -> RoadDensityTier.WALKWAY
        passCount >= RoadDensityTier.LANE.minPassCount -> RoadDensityTier.LANE
        else -> RoadDensityTier.TRAIL
    }

    private fun smoothTiers(tiers: List<RoadDensityTier>): List<RoadDensityTier> {
        if (tiers.size <= 2) return tiers
        val smoothed = tiers.toMutableList()
        for (index in 1 until tiers.lastIndex) {
            val previous = smoothed[index - 1]
            if (tiers[index] != previous && tiers[index + 1] == previous) smoothed[index] = previous
        }
        return smoothed
    }

    private fun toGridCell(latitude: Double, longitude: Double): Pair<Int, Int> =
        (latitude / CELL_SIZE_DEG).toInt() to (longitude / CELL_SIZE_DEG).toInt()

    private fun fastDistanceMeters(first: LatLng, second: LatLng): Double {
        val latitudeMeters = (first.latitude - second.latitude) * 111_000.0
        val longitudeMeters = (first.longitude - second.longitude) * 111_000.0 *
            cos(Math.toRadians(first.latitude))
        return hypot(latitudeMeters, longitudeMeters)
    }
}
