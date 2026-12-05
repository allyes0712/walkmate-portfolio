package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.*
import org.junit.Assert.*
import org.junit.Test

class RouteTapSnapperTest {
    @Test fun tapSnapsToInteriorRatherThanClosestRecordedVertex() {
        val result = RouteTapSnapper.snap(listOf(RouteScreenPoint(0.0, 0.0), RouteScreenPoint(100.0, 0.0)),
            RouteScreenPoint(40.0, 8.0), 14.0)!!
        assertEquals(0, result.segmentIndex)
        assertEquals(0.4, result.fraction, 0.000001)
    }

    @Test fun rejectsFarTapsAndEmptyRoutes() {
        assertNull(RouteTapSnapper.snap(listOf(RouteScreenPoint(0.0, 0.0), RouteScreenPoint(100.0, 0.0)),
            RouteScreenPoint(40.0, 15.0), 14.0))
        assertNull(RouteTapSnapper.snap(emptyList(), RouteScreenPoint(0.0, 0.0), 14.0))
    }

    @Test fun rotatedRouteChoosesNearestSegmentAndClampsEndpoints() {
        val points = listOf(RouteScreenPoint(0.0, 0.0), RouteScreenPoint(0.0, 100.0), RouteScreenPoint(100.0, 100.0))
        val snap = RouteTapSnapper.snap(points, RouteScreenPoint(70.0, 108.0), 14.0)!!
        assertEquals(1, snap.segmentIndex)
        assertEquals(0.7, snap.fraction, 0.000001)
        assertEquals(0.0, RouteTapSnapper.snap(points, RouteScreenPoint(0.0, -5.0), 14.0)!!.fraction, 0.0)
    }

    @Test fun duplicateCoordinatesDoNotProduceNaN() {
        val point = RouteScreenPoint(1.0, 2.0)
        assertEquals(0.0, RouteTapSnapper.snap(listOf(point, point), point, 14.0)!!.fraction, 0.0)
    }
}
