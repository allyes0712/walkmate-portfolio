package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.HistoryDistanceClusters
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryDistanceClustersTest {
    private fun point(id: String, meters: Double) = MapLibreHistoryPoint(
        id, LatLng(meters / 111195.08, 0.0), 0, 1
    )

    @Test fun radiusChangesGroupingAndPreservesHistoryCount() {
        val points = listOf(point("a", 0.0), point("b", 100.0), point("c", 1000.0), point("d", 2500.0))
        val near = HistoryDistanceClusters.build(points, 150.0).features()!!
        val far = HistoryDistanceClusters.build(points, 2000.0).features()!!
        assertEquals(listOf(2, 1, 1), near.map { it.getNumberProperty("history_count").toInt() })
        assertEquals(listOf(3, 1), far.map { it.getNumberProperty("history_count").toInt() })
        assertEquals(HistoryDistanceClusters.build(points, 150.0).toJson(), HistoryDistanceClusters.build(points.reversed(), 150.0).toJson())
    }

    @Test fun usesAnchorRadiusRatherThanChainingNeighbors() {
        val points = listOf(point("a", 0.0), point("b", 100.0), point("c", 200.0))
        assertEquals(2, HistoryDistanceClusters.build(points, 150.0).features()!!.size)
        assertEquals(0, HistoryDistanceClusters.build(emptyList(), 150.0).features()!!.size)
    }

    @Test fun placesClusterAtMemberCenterInsteadOfFirstRecord() {
        val clustered = HistoryDistanceClusters.buildForZoom(
            listOf(point("a", 0.0), point("b", 100.0)),
            15f
        ).single()

        val centerMeters = clustered.position.latitude * 111195.08
        assertTrue(centerMeters in 49.9..50.1)
    }

    @Test fun usesMapZoomBandsFor3dClusters() {
        val points = listOf(
            point("a", 0.0),
            point("b", 100.0),
            point("c", 1000.0),
            point("d", 4000.0),
            point("e", 7000.0)
        )

        assertEquals(5, HistoryDistanceClusters.buildForZoom(points, 15.01f).size)
        assertEquals(listOf(2, 1, 1, 1), HistoryDistanceClusters.buildForZoom(points, 15f).map { it.count })
        assertEquals(listOf(3, 1, 1), HistoryDistanceClusters.buildForZoom(points, 14f).map { it.count })
        assertEquals(listOf(4, 1), HistoryDistanceClusters.buildForZoom(points, 13f).map { it.count })
    }
}
