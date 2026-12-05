package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.recommendation.CourseLength
import com.example.chatagent.feature.chat.recommendation.SimilarWalkingCourses
import com.example.chatagent.feature.chat.recommendation.WalkingCourse
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SimilarWalkingCoursesTest {
    private val start = 1_700_000_000_000L

    private fun north(meters: Int) = LatLng(37.0 + meters / 111_195.0, 127.0)
    private fun walk(id: String, meters: Int, interval: Long = 12_000, offset: Int = 0): HistoryItem {
        val points = (0..meters step 20).map { north(it + offset) }
        return HistoryItem(id = id, timestamp = start, isWalkRecord = true, routePoints = points,
            routePointTimings = points.indices.map { RoutePointTiming(start + it * interval, it * interval) },
            // 비교 결과에 원본 산책 전체의 집계값이 섞이면 검증이 실패한다.
            walkDistanceMeters = 5_000f, walkDurationSeconds = 3_600)
    }

    @Test fun splitsBeforeClassificationAndKeepsBothEndsOfEachObservedChunk() {
        val a = walk("mixed", 240)
        val b = walk("mixed", 220, offset = 1200)
        val secondStart = a.routePointTimings.last()!!.recordedAtEpochMs + 45_001
        val mixed = a.copy(routePoints = a.routePoints + b.routePoints,
            routePointTimings = a.routePointTimings + b.routePointTimings.map { it!!.copy(recordedAtEpochMs = secondStart + it.elapsedRealtimeMs) })
        val parts = WalkingCourse.from(mixed)
        assertEquals(2, parts.size)
        assertEquals(listOf("mixed", "mixed"), parts.map { it.historyId })
        assertEquals(a.routePoints, parts[0].points)
        assertEquals(b.routePoints, parts[1].points)
        assertEquals(secondStart, parts[1].startMillis)
        assertEquals(144_000L, parts[0].durationMillis)
        assertEquals(220.0, parts[1].lengthMeters, 1.0)
        assertEquals(1, WalkingCourse.from(walk("boundary", 240, interval = 45_000)).size)
    }

    @Test fun requiresTimedContinuousWalkingEvidence() {
        val base = walk("b", 400)
        val invalid = listOf(base.copy(isWalkRecord = false), base.copy(routePointTimings = emptyList()),
            base.copy(routePointTimings = base.routePointTimings.mapIndexed { i, t -> if (i == 1) null else t }),
            base.copy(routePointTimings = base.routePointTimings.reversed()), walk("vehicle", 400, 2_000),
            walk("short", 180), base.copy(routePoints = base.routePoints.map { LatLng(Double.NaN, it.longitude) }))
        invalid.forEach { assertTrue(WalkingCourse.from(it).isEmpty()) }
    }

    @Test fun recommendsBothDirectionsUsingSegmentGeometryAndMeasuredTime() = runTest {
        val base = WalkingCourse.from(walk("base", 400)).single()
        val longer = WalkingCourse.from(walk("long", 600, interval = 8_000)).single()
        val shorter = WalkingCourse.from(walk("short", 260)).single()
        val matches = SimilarWalkingCourses.compare(base, listOf(base, shorter, longer))
        val long = matches.getValue(CourseLength.LONGER)
        assertEquals("long", long.alternative.historyId)
        assertEquals(200.0, long.extraMeters, 1.0)
        assertEquals(0L, long.extraMillis)
        assertEquals(0.0, long.startDistanceMeters, 0.01)
        assertTrue(long.alternativeOverlap in 0.6..0.8)
        val newSection = long.differentParts.single()
        assertTrue(newSection.first().latitude >= north(420).latitude)
        assertEquals(longer.points.last(), newSection.last())
        val short = matches.getValue(CourseLength.SHORTER)
        assertEquals("short", short.alternative.historyId)
        assertEquals(-140.0, short.extraMeters, 1.0)
        assertEquals(-84_000L, short.extraMillis)
        assertTrue(short.differentParts.isEmpty())
    }

    @Test fun skipsRepeatTracesDistantStartsPoorOverlapAndExtremeLengths() = runTest {
        val base = WalkingCourse.from(walk("base", 400)).single()
        val sideRoad = walk("side", 600).let { record ->
            record.copy(routePoints = record.routePoints.indices.map { LatLng(37.0, 127.0 + it * 0.0002) })
        }
        val others = listOf(walk("repeat", 440), walk("distant", 560, offset = 1500),
            walk("crossing", 560, offset = 390), walk("length", 900), sideRoad)
        assertTrue(SimilarWalkingCourses.compare(base, others.flatMap(WalkingCourse::from)).isEmpty())
    }

    @Test fun rankingUsesBothOverlapDirectionsAndHasStableTies() = runTest {
        val base = WalkingCourse.from(walk("base", 400)).single()
        val inputs = listOf(walk("z", 600), walk("a", 600), walk("mostly-elsewhere", 600, offset = 220))
        for (order in listOf(inputs, inputs.reversed())) {
            val match = SimilarWalkingCourses.compare(base, order.flatMap(WalkingCourse::from)).getValue(CourseLength.LONGER)
            assertEquals("a", match.alternative.historyId)
        }
    }
}
