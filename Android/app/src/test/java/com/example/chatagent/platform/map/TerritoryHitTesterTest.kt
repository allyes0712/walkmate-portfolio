package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell
import com.example.chatagent.platform.map.route.RoadDensityTier
import com.example.chatagent.platform.map.territory.TerritoryHitTester
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import androidx.compose.ui.graphics.Color

class TerritoryHitTesterTest {

    private val polygon = listOf(
        LatLng(37.5000, 127.0000),
        LatLng(37.5010, 127.0000),
        LatLng(37.5010, 127.0010),
        LatLng(37.5000, 127.0010)
    )

    private val cell = MapCell(
        id = "cell_1",
        polygon = polygon,
        center = LatLng(37.5005, 127.0005),
        neighborIds = emptySet()
    )

    private val paintedCell = PaintedMapCell(
        cellId = "cell_1",
        historyId = "history_123",
        color = 0xFF12AB34.toInt()
    )

    @Test
    fun testClickInsidePolygonReturnsHistoryId() {
        val clickInside = LatLng(37.5005, 127.0005)
        val result = TerritoryHitTester.findTappedHistoryId(
            clickPoint = clickInside,
            cells = listOf(cell),
            paintedCells = listOf(paintedCell)
        )
        assertEquals("history_123", result)
    }

    @Test
    fun testClickNearCellReturnsHistoryId() {
        // 셀 중심에서 약 22m 떨어진 지점 (maxProximityMeters 50m 이내)
        val clickNear = LatLng(37.5007, 127.0005)
        val result = TerritoryHitTester.findTappedHistoryId(
            clickPoint = clickNear,
            cells = listOf(cell),
            paintedCells = listOf(paintedCell)
        )
        assertEquals("history_123", result)
    }

    @Test
    fun testClickFarAwayReturnsNull() {
        // 셀에서 수백 미터 떨어진 지점
        val clickFar = LatLng(37.5100, 127.0100)
        val result = TerritoryHitTester.findTappedHistoryId(
            clickPoint = clickFar,
            cells = listOf(cell),
            paintedCells = listOf(paintedCell)
        )
        assertNull(result)
    }
}
