package com.example.chatagent.feature.walking

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.walking.presentation.chooseSavedMemoRouteGuide
import com.example.chatagent.feature.walking.presentation.chooseSavedCoordinateRouteGuide
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedMemoRouteGuideTest {
    @Test fun choosesTheRecordedRouteNearestTheWalkerAndEndsAtTheMemo() {
        val nearMemo = RouteMemo(id = "near-memo", latitude = 37.0, longitude = 127.002, text = "근처")
        val farMemo = RouteMemo(id = "far-memo", latitude = 37.001, longitude = 127.002, text = "다른 기록")
        val near = HistoryItem(id = "near", routePoints = listOf(
            LatLng(37.0, 127.0), LatLng(37.0, 127.001), LatLng(37.0, 127.002)
        ), routeMemos = listOf(nearMemo))
        val far = HistoryItem(id = "far", routePoints = listOf(
            LatLng(37.001, 127.0), LatLng(37.001, 127.001), LatLng(37.001, 127.002)
        ), routeMemos = listOf(farMemo))

        val guide = chooseSavedMemoRouteGuide(
            listOf(far, near),
            listOf(SavedRouteMemo("far", farMemo), SavedRouteMemo("near", nearMemo)),
            LatLng(37.0, 127.0005)
        )!!

        assertEquals("near", guide.recordId)
        assertEquals(127.0005, guide.points.first().longitude, 0.000001)
        assertEquals(LatLng(37.0, 127.002), guide.points.last())
        assertTrue(guide.points.size >= 3)
    }

    @Test fun reversesTheRecordedSectionWhenTheWalkerStartsBeyondTheMemo() {
        val memo = RouteMemo(id = "memo", latitude = 37.0, longitude = 127.0, text = "도착")
        val record = HistoryItem(id = "route", routePoints = listOf(
            LatLng(37.0, 127.0), LatLng(37.0, 127.001), LatLng(37.0, 127.002)
        ), routeMemos = listOf(memo))

        val guide = chooseSavedMemoRouteGuide(
            listOf(record), listOf(SavedRouteMemo("route", memo)), LatLng(37.0, 127.002)
        )!!

        assertEquals(127.002, guide.points.first().longitude, 0.000001)
        assertEquals(127.0, guide.points.last().longitude, 0.000001)
    }

    @Test fun doesNotSuggestAnUnconnectedRecordedRoute() {
        val memo = RouteMemo(id = "memo", latitude = 37.0, longitude = 127.001, text = "도착")
        val record = HistoryItem(id = "route", routePoints = listOf(
            LatLng(37.0, 127.0), LatLng(37.0, 127.001)
        ), routeMemos = listOf(memo))

        assertNull(chooseSavedMemoRouteGuide(
            listOf(record), listOf(SavedRouteMemo("route", memo)), LatLng(37.01, 127.0)
        ))
    }

    @Test fun arbitraryTappedCoordinateUsesNearbySavedRouteWithoutAMemo() {
        val near = HistoryItem(id = "near", routePoints = listOf(
            LatLng(37.0, 127.0), LatLng(37.0, 127.001), LatLng(37.0, 127.002)
        ))
        val far = HistoryItem(id = "far", routePoints = listOf(
            LatLng(37.001, 127.0), LatLng(37.001, 127.002)
        ))

        val guide = chooseSavedCoordinateRouteGuide(
            listOf(far, near), LatLng(37.0, 127.0005), LatLng(37.0, 127.0015)
        )!!

        assertEquals("near", guide.recordId)
        assertEquals(127.0005, guide.points.first().longitude, 0.000001)
        assertEquals(127.0015, guide.points.last().longitude, 0.000001)
    }

    @Test fun arbitraryTappedCoordinateOutsideSavedRoutesHasNoGuide() {
        val record = HistoryItem(id = "route", routePoints = listOf(
            LatLng(37.0, 127.0), LatLng(37.0, 127.001)
        ))

        assertNull(chooseSavedCoordinateRouteGuide(
            listOf(record), LatLng(37.0, 127.0), LatLng(37.01, 127.01)
        ))
    }
}
