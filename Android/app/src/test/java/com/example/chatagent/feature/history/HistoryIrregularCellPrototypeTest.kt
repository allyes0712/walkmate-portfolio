package com.example.chatagent.feature.history

import com.example.chatagent.platform.map.model.HistoryIrregularCellPrototype
import com.example.chatagent.platform.map.model.HistoryMapPoint
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// TEST: History-based irregular territory prototype
class HistoryIrregularCellPrototypeTest {
    private val gangnam = LatLng(37.4979, 127.0276)

    @Test
    fun noHistoryProducesNoCellsAndNoPaint() {
        val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(emptyList())

        assertTrue(cells.isEmpty())
        assertTrue(HistoryIrregularCellPrototype.resolvePaintedCells(emptyList(), cells).isEmpty())
    }

    @Test
    fun oneHistoryPaintsOneCell() {
        val histories = listOf(history("first", 1L, gangnam))
        val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(histories.map { it.position })

        assertEquals(1, HistoryIrregularCellPrototype.resolvePaintedCells(histories, cells).size)
    }

    @Test
    fun threeHistoriesAtSameLocationPaintThreeConnectedCells() {
        val histories = listOf(
            history("first", 1L, gangnam),
            history("second", 2L, gangnam),
            history("third", 3L, gangnam)
        )
        val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(histories.map { it.position })
        val painted = HistoryIrregularCellPrototype.resolvePaintedCells(histories, cells)
        val cellsById = cells.associateBy { it.id }

        assertEquals(3, painted.size)
        val paintedIds = painted.map { it.cellId }.toSet()
        painted.forEach { paintedCell ->
            assertTrue(cellsById.getValue(paintedCell.cellId).neighborIds.any { it in paintedIds })
        }
    }

    @Test
    fun distantHistoryCreatesIndependentIsland() {
        val distant = LatLng(37.5079, 127.0476)
        val histories = listOf(
            history("first", 1L, gangnam),
            history("distant", 2L, distant)
        )
        val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(histories.map { it.position })
        val painted = HistoryIrregularCellPrototype.resolvePaintedCells(histories, cells)
        val cellsById = cells.associateBy { it.id }
        val paintedCells = painted.map { cellsById.getValue(it.cellId) }

        assertEquals(2, painted.size)
        assertFalse(paintedCells[0].neighborIds.contains(paintedCells[1].id))
    }

    @Test
    fun sameLocationsAlwaysGenerateSameCells() {
        val locations = listOf(gangnam, LatLng(37.4982, 127.0281))

        val first = HistoryIrregularCellPrototype.buildCellsAroundHistory(locations)
        val second = HistoryIrregularCellPrototype.buildCellsAroundHistory(locations)

        assertEquals(first, second)
    }

    @Test
    fun eachExpandedCellKeepsTheColorOfItsHistory() {
        val histories = listOf(
            history("red", 1L, gangnam, 0xFFFF0000.toInt()),
            history("blue", 2L, gangnam, 0xFF0000FF.toInt()),
            history("green", 3L, gangnam, 0xFF00FF00.toInt())
        )
        val cells = HistoryIrregularCellPrototype.buildCellsAroundHistory(histories.map { it.position })

        val painted = HistoryIrregularCellPrototype.resolvePaintedCells(histories, cells)

        assertEquals(histories.map { it.color }, painted.map { it.color })
        assertEquals(histories.map { it.id }, painted.map { it.historyId })
    }

    private fun history(
        id: String,
        timestamp: Long,
        position: LatLng,
        color: Int = 0xFF79AE6F.toInt()
    ) = HistoryMapPoint(
        id = id,
        timestamp = timestamp,
        position = position,
        color = color
    )
}
