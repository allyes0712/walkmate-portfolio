package com.example.chatagent.platform.map

import androidx.compose.ui.graphics.Color
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.map.route.RoadDensityTier
import com.example.chatagent.feature.history.presentation.map.route.RouteDensityAnalyzer
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteDensityAnalyzerTest {

    private val defaultColor = Color(0xFF79AE6F)

    @Test
    fun testSingleWalkRecordProducesTrail() {
        val record1 = HistoryItem(
            id = "walk_1",
            latitude = 37.5000,
            longitude = 127.0000,
            routePoints = listOf(
                LatLng(37.5000, 127.0000),
                LatLng(37.5010, 127.0000),
                LatLng(37.5020, 127.0000)
            ),
            isWalkRecord = true
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = listOf(record1),
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Segments should not be empty", segments.isNotEmpty())
        assertTrue("Single walk record should be TRAIL", segments.all { it.tier == RoadDensityTier.TRAIL })
    }

    @Test
    fun testTwoOverlappingWalksWithinBufferBecomeLane() {
        // Route 1
        val record1 = HistoryItem(
            id = "walk_1",
            latitude = 37.5000,
            longitude = 127.0000,
            routePoints = listOf(
                LatLng(37.5000, 127.0000),
                LatLng(37.5010, 127.0000),
                LatLng(37.5020, 127.0000)
            ),
            isWalkRecord = true
        )

        // Route 2: ~8m offset from Route 1 due to natural GPS drift
        val record2 = HistoryItem(
            id = "walk_2",
            latitude = 37.5000,
            longitude = 127.00008,
            routePoints = listOf(
                LatLng(37.50002, 127.00008),
                LatLng(37.50103, 127.00007),
                LatLng(37.50201, 127.00008)
            ),
            isWalkRecord = true
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = listOf(record1, record2),
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Segments should not be empty", segments.isNotEmpty())
        assertTrue("2 overlapping walks should become LANE (골목길)", segments.any { it.tier == RoadDensityTier.LANE })
    }

    @Test
    fun testThreeOverlappingWalksBecomeWalkway() {
        fun makeRecord(id: String, offsetMetersApprox: Double): HistoryItem {
            val dLng = offsetMetersApprox / 88000.0
            return HistoryItem(
                id = id,
                latitude = 37.5000,
                longitude = 127.0000 + dLng,
                routePoints = listOf(
                    LatLng(37.5000, 127.0000 + dLng),
                    LatLng(37.5010, 127.0000 + dLng),
                    LatLng(37.5020, 127.0000 + dLng)
                ),
                isWalkRecord = true
            )
        }

        val records = listOf(
            makeRecord("walk_1", 0.0),
            makeRecord("walk_2", 3.0),
            makeRecord("walk_3", 6.0)
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = records,
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Segments should contain WALKWAY (산책로) for 3 overlapping walks", segments.any { it.tier == RoadDensityTier.WALKWAY })
    }

    @Test
    fun testFourOverlappingWalksBecomeStreet() {
        fun makeRecord(id: String, offsetMetersApprox: Double): HistoryItem {
            val dLng = offsetMetersApprox / 88000.0
            return HistoryItem(
                id = id,
                latitude = 37.5000,
                longitude = 127.0000 + dLng,
                routePoints = listOf(
                    LatLng(37.5000, 127.0000 + dLng),
                    LatLng(37.5010, 127.0000 + dLng),
                    LatLng(37.5020, 127.0000 + dLng)
                ),
                isWalkRecord = true
            )
        }

        val records = listOf(
            makeRecord("walk_1", 0.0),
            makeRecord("walk_2", 3.0),
            makeRecord("walk_3", 6.0),
            makeRecord("walk_4", 9.0)
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = records,
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Segments should contain STREET (거리) for 4 overlapping walks", segments.any { it.tier == RoadDensityTier.STREET })
    }

    @Test
    fun testFiveOverlappingWalksBecomeAvenue() {
        fun makeRecord(id: String, offsetMetersApprox: Double): HistoryItem {
            val dLng = offsetMetersApprox / 88000.0
            return HistoryItem(
                id = id,
                latitude = 37.5000,
                longitude = 127.0000 + dLng,
                routePoints = listOf(
                    LatLng(37.5000, 127.0000 + dLng),
                    LatLng(37.5010, 127.0000 + dLng),
                    LatLng(37.5020, 127.0000 + dLng)
                ),
                isWalkRecord = true
            )
        }

        val records = listOf(
            makeRecord("walk_1", 0.0),
            makeRecord("walk_2", 2.5),
            makeRecord("walk_3", 5.0),
            makeRecord("walk_4", 7.5),
            makeRecord("walk_5", 10.0)
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = records,
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Segments should contain AVENUE (대로) for 5 overlapping walks", segments.any { it.tier == RoadDensityTier.AVENUE })
    }

    @Test
    fun testDisjointWalksRemainTrail() {
        // Gangnam
        val record1 = HistoryItem(
            id = "walk_1",
            latitude = 37.5000,
            longitude = 127.0000,
            routePoints = listOf(
                LatLng(37.5000, 127.0000),
                LatLng(37.5010, 127.0000),
                LatLng(37.5020, 127.0000)
            ),
            isWalkRecord = true
        )

        // Mapo (kilometers away)
        val record2 = HistoryItem(
            id = "walk_2",
            latitude = 37.5500,
            longitude = 126.9000,
            routePoints = listOf(
                LatLng(37.5500, 126.9000),
                LatLng(37.5510, 126.9000),
                LatLng(37.5520, 126.9000)
            ),
            isWalkRecord = true
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = listOf(record1, record2),
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue("Disjoint walks should all remain TRAIL", segments.all { it.tier == RoadDensityTier.TRAIL })
    }

    @Test
    fun testSelectedRecordIdIsFlagged() {
        val record1 = HistoryItem(
            id = "walk_1",
            latitude = 37.5000,
            longitude = 127.0000,
            routePoints = listOf(
                LatLng(37.5000, 127.0000),
                LatLng(37.5010, 127.0000)
            ),
            isWalkRecord = true
        )
        val record2 = HistoryItem(
            id = "walk_2",
            latitude = 37.6000,
            longitude = 127.0000,
            routePoints = listOf(
                LatLng(37.6000, 127.0000),
                LatLng(37.6010, 127.0000)
            ),
            isWalkRecord = true
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = listOf(record1, record2),
            selectedRecordIds = setOf("walk_2"),
            defaultThemeColor = defaultColor
        )

        val seg1 = segments.first { it.recordId == "walk_1" }
        val seg2 = segments.first { it.recordId == "walk_2" }

        assertEquals(false, seg1.isSelected)
        assertEquals(true, seg2.isSelected)
    }

    @Test
    fun reversedDirectionStillCountsAsTheSameRoute() {
        val points = listOf(
            LatLng(37.5, 127.0),
            LatLng(37.501, 127.0),
            LatLng(37.502, 127.0)
        )
        val records = listOf(
            HistoryItem(id = "forward", routePoints = points, isWalkRecord = true),
            HistoryItem(id = "reverse", routePoints = points.reversed(), isWalkRecord = true)
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = records,
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue(segments.all { it.tier == RoadDensityTier.LANE })
    }

    @Test
    fun halfOverlapDoesNotCountAsTheSameRoute() {
        val first = HistoryItem(
            id = "first",
            routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.504, 127.0)),
            isWalkRecord = true
        )
        val second = HistoryItem(
            id = "second",
            routePoints = listOf(LatLng(37.502, 127.0), LatLng(37.506, 127.0)),
            isWalkRecord = true
        )

        val segments = RouteDensityAnalyzer.analyzeRoadSegments(
            records = listOf(first, second),
            selectedRecordIds = emptySet(),
            defaultThemeColor = defaultColor
        )

        assertTrue(segments.all { it.tier == RoadDensityTier.TRAIL })
    }
}
