package com.example.chatagent.platform.map

import com.example.chatagent.platform.rendering3d.scene.Plant3DManager
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell
import com.example.chatagent.feature.walking.presentation.resolveSelectedRouteRecords
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.MapLibrePointGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryGeoJsonMapper
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// TEST: MapLibre History territory rendering prototype
class MapLibreTerritoryMapTest {
    private val cell = MapCell(
        id = "cell-1",
        polygon = listOf(
            LatLng(37.0, 127.0),
            LatLng(37.0, 127.001),
            LatLng(37.001, 127.001),
            LatLng(37.001, 127.0)
        ),
        center = LatLng(37.0005, 127.0005),
        neighborIds = emptySet()
    )

    @Test
    fun normalModeExportsOnlyPaintedCellsWithHistoryColor() {
        val features = TerritoryGeoJsonMapper.paintedCellsToGeoJson(
            cells = listOf(cell, cell.copy(id = "unpainted")),
            paintedCells = listOf(
                PaintedMapCell("cell-1", "history-1", 0xFF12AB34.toInt())
            ),
            includeUnpaintedForDebug = false
        ).features().orEmpty()

        assertEquals(1, features.size)
        assertEquals("cell-1", features.single().getStringProperty("cellId"))
        assertEquals("#12AB34", features.single().getStringProperty("fillColor"))
    }

    @Test
    fun polygonRingIsClosedForGeoJsonStyleSource() {
        val feature = TerritoryGeoJsonMapper.paintedCellsToGeoJson(
            cells = listOf(cell),
            paintedCells = listOf(PaintedMapCell("cell-1", "history-1", 0xFF00FF00.toInt())),
            includeUnpaintedForDebug = false
        ).features().orEmpty().single()
        val json = feature.toJson()

        assertTrue(json.contains("]]]"))
    }

    @Test
    fun debugModeCanExportUnpaintedCellsWithoutChangingPaintedSelection() {
        val features = TerritoryGeoJsonMapper.paintedCellsToGeoJson(
            cells = listOf(cell, cell.copy(id = "unpainted")),
            paintedCells = listOf(PaintedMapCell("cell-1", "history-1", 0xFF00FF00.toInt())),
            includeUnpaintedForDebug = true
        ).features().orEmpty()

        assertEquals(2, features.size)
        assertEquals(1, features.count { it.getBooleanProperty("painted") })
    }

    @Test
    fun historyPointSourceContainsIdColorAndCount() {
        val features = MapLibrePointGeoJsonMapper.historyPointsToGeoJson(
            listOf(MapLibreHistoryPoint("cluster-1", cell.center, 0xFF12AB34.toInt(), 3))
        ).features().orEmpty()

        assertEquals(1, features.size)
        assertEquals("cluster-1", features.single().getStringProperty("pointId"))
        assertEquals("#12AB34", features.single().getStringProperty("pointColor"))
        assertEquals(3, features.single().getNumberProperty("count").toInt())
    }

    @Test
    fun currentLocationSourceIsEmptyUntilAccuratePositionIsProvided() {
        assertTrue(MapLibrePointGeoJsonMapper.currentLocationToGeoJson(null).features().orEmpty().isEmpty())
        assertEquals(
            1,
            MapLibrePointGeoJsonMapper.currentLocationToGeoJson(cell.center).features().orEmpty().size
        )
    }

    @Test
    fun routeCountSelectsEachGrowthStage() {
        assertEquals(Plant3DManager.PlantType.SPROUT, Plant3DManager.resolveType("pt", 1))
        assertEquals(Plant3DManager.PlantType.GRASS, Plant3DManager.resolveType("pt", 2))
        assertEquals(Plant3DManager.PlantType.BUSH, Plant3DManager.resolveType("pt", 3))
        assertEquals(Plant3DManager.PlantType.BUSH, Plant3DManager.resolveType("pt", 4))
        assertEquals(Plant3DManager.PlantType.TREE, Plant3DManager.resolveType("pt", 5))
        assertEquals(Plant3DManager.PlantType.TREE, Plant3DManager.resolveType("pt", 6))
        assertEquals(Plant3DManager.PlantType.TREE, Plant3DManager.resolveType("pt", 20))
    }

    @Test
    fun photoColorUsesAFlowerModelRegardlessOfGrowthCount() {
        val type = Plant3DManager.resolveType("photo-record", 20, true)
        assertTrue(type == Plant3DManager.PlantType.DAISY || type == Plant3DManager.PlantType.TULIP)
    }

    @Test
    fun recordWithoutRouteHighlightsWalkFromSameHistoryCluster() {
        val photo = HistoryItem(id = "photo", photoPath = "/photo.jpg")
        val walk = HistoryItem(
            id = "walk",
            routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.001, 127.001))
        )
        val cluster = HistoryCluster("cluster", cell.center, "", listOf(photo, walk))

        val selected = resolveSelectedRouteRecords(listOf(photo, walk), cluster, photo.id)

        assertEquals(listOf(walk), selected)
    }
}
