package com.example.chatagent.platform.map.territory

import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.MapLibrePointGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryGeoJsonMapper
import com.example.chatagent.platform.map.territory.historyPointMarkerImageId
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell

import android.graphics.Color
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

// TEST: MapLibre territory prototype
object TerritoryGeoJsonMapper {
    // TEST: Slight render-only overlap softens visible seams between adjacent cells.
    private const val RENDER_OVERLAP_FACTOR = 1.06

    fun paintedCellsToGeoJson(
        cells: Collection<MapCell>,
        paintedCells: Collection<PaintedMapCell>,
        includeUnpaintedForDebug: Boolean = false
    ): FeatureCollection {
        val paintedByCellId = paintedCells.associateBy { it.cellId }
        val cellsToExport = if (includeUnpaintedForDebug) {
            cells
        } else {
            cells.filter { it.id in paintedByCellId }
        }
        val features = cellsToExport.map { cell ->
            val renderPolygon = if (cell.id in paintedByCellId) {
                cell.polygon.map { point ->
                    val latitude = cell.center.latitude +
                        (point.latitude - cell.center.latitude) * RENDER_OVERLAP_FACTOR
                    val longitude = cell.center.longitude +
                        (point.longitude - cell.center.longitude) * RENDER_OVERLAP_FACTOR
                    com.google.android.gms.maps.model.LatLng(latitude, longitude)
                }
            } else {
                cell.polygon
            }
            val ring = renderPolygon
                .map { Point.fromLngLat(it.longitude, it.latitude) }
                .toMutableList()
            if (ring.isNotEmpty()) ring += ring.first()
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))).apply {
                addStringProperty("cellId", cell.id)
                addStringProperty("fillColor", paintedByCellId[cell.id]?.color.toHexColor())
                addBooleanProperty("painted", cell.id in paintedByCellId)
                addNumberProperty("centerLatitude", cell.center.latitude)
                addNumberProperty("centerLongitude", cell.center.longitude)
            }
        }
        return FeatureCollection.fromFeatures(features)
    }

    private fun Int?.toHexColor(): String {
        val color = this ?: Color.TRANSPARENT
        return String.format("#%06X", 0xFFFFFF and color)
    }
}

// TEST: MapLibre territory prototype
data class MapLibreHistoryPoint(
    val id: String,
    val position: com.google.android.gms.maps.model.LatLng,
    val color: Int,
    val count: Int,
    val colors: List<Int> = listOf(color),
    val hasPhotoColor: Boolean = false,
    val selectionId: String = id,
    val isLandmarkTree: Boolean = false,
    val selectionIds: Set<String> = setOf(selectionId)
)

// TEST: MapLibre territory prototype
object MapLibrePointGeoJsonMapper {
    fun historyPointsToGeoJson(
        points: Collection<MapLibreHistoryPoint>,
        selectedPointIds: Set<String> = emptySet(),
        markerImageIdProvider: (point: MapLibreHistoryPoint, isSelected: Boolean) -> String = { point, isSelected ->
            historyPointMarkerImageId(point.colors, point.count, isSelected)
        }
    ): FeatureCollection {
        val sortedPoints = if (selectedPointIds.isEmpty()) points.toList() else {
            val (selected, unselected) = points.partition { it.id in selectedPointIds }
            unselected + selected
        }
        return FeatureCollection.fromFeatures(sortedPoints.map { point ->
            val isSelected = point.id in selectedPointIds
            Feature.fromGeometry(Point.fromLngLat(point.position.longitude, point.position.latitude)).apply {
                addStringProperty("pointId", point.id)
                addStringProperty("pointColor", String.format("#%06X", 0xFFFFFF and point.color))
                addStringProperty("markerImageId", markerImageIdProvider(point, isSelected))
                addNumberProperty("count", point.count)
                addBooleanProperty("isSelected", isSelected)
            }
        })
    }

    fun currentLocationToGeoJson(
        position: com.google.android.gms.maps.model.LatLng?
    ): FeatureCollection = FeatureCollection.fromFeatures(
        position?.let {
            listOf(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
        }.orEmpty()
    )
}

// TEST: Shared History point asset prototype
internal fun historyPointMarkerImageId(colors: List<Int>, count: Int, isSelected: Boolean = false): String =
    "history-point-marker-${colors.joinToString("-") { String.format("%06X", 0xFFFFFF and it) }}-${count.coerceAtMost(999)}${if (isSelected) "-selected" else ""}"
