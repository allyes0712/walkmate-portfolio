package com.example.chatagent.feature.walking

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.data.WalkRecordAddress
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkRecordAddressTest {
    private val route = listOf(LatLng(37.5, 127.0), LatLng(37.502, 127.0))
    private val recovered = HistoryItem(
        id = "recovered",
        timestamp = 123_000L,
        locationAddress = "복구한 산책 기록",
        latitude = route.last().latitude,
        longitude = route.last().longitude,
        routePoints = route,
        walkDurationSeconds = 100L,
        walkDistanceMeters = 220f,
        walkStepCount = 350L,
        note = "기존 메모",
        mediaTitle = "기존 음악",
        isWalkRecord = true
    )

    @Test fun recoveredWalkUsesRouteMidpointAndPreservesOtherFields() {
        val position = WalkRecordAddress.position(recovered)!!
        assertEquals(37.501, position.latitude, 0.000001)
        val latest = recovered.copy(note = "조회 중 수정한 메모")
        val updated = WalkRecordAddress.applyResolved(recovered, latest, position, "서울특별시 테스트 주소")
        assertEquals(
            latest.copy(locationAddress = "서울특별시 테스트 주소", latitude = position.latitude, longitude = position.longitude),
            updated
        )
        assertFalse(WalkRecordAddress.needsRepair(updated))
    }

    @Test fun photoPositionTakesPrecedenceOverRouteMidpoint() {
        val photo = recovered.copy(photoPath = "photo.jpg", latitude = 37.51, longitude = 127.01)
        assertEquals(LatLng(37.51, 127.01), WalkRecordAddress.position(photo))
    }

    @Test fun failedOrBlankLookupKeepsPlaceholderEligibleForRetry() {
        for (address in listOf(null, "", "   ")) {
            val unchanged = WalkRecordAddress.applyResolved(recovered, recovered, WalkRecordAddress.position(recovered), address)
            assertEquals(recovered, unchanged)
            assertTrue(WalkRecordAddress.needsRepair(unchanged))
        }
    }

    @Test fun onlyTemporaryWalkAddressesAreEligible() {
        for (address in listOf("복구한 산책 기록", "산책 기록", "", "위도 37.5000, 경도 127.0000")) {
            assertTrue(WalkRecordAddress.needsRepair(recovered.copy(locationAddress = address)))
        }
        assertFalse(WalkRecordAddress.needsRepair(recovered.copy(locationAddress = "내가 정한 장소")))
        assertFalse(WalkRecordAddress.needsRepair(recovered.copy(isWalkRecord = false)))
    }

    @Test fun staleLookupPreservesUserEditedAddressRoutePhotoAndPosition() {
        val edits = listOf(
            recovered.copy(locationAddress = "직접 수정한 주소"),
            recovered.copy(routePoints = route + LatLng(37.51, 127.01)),
            recovered.copy(photoPath = "new.jpg"),
            recovered.copy(latitude = 37.51),
            recovered.copy(longitude = 127.01)
        )
        for (edited in edits) {
            assertEquals(edited, WalkRecordAddress.applyResolved(recovered, edited, WalkRecordAddress.position(recovered), "늦게 도착한 주소"))
        }
    }

    @Test fun noCoordinatesDoNotProduceAnInventedAddress() {
        val noPosition = recovered.copy(routePoints = emptyList(), latitude = null, longitude = null)
        assertNull(WalkRecordAddress.position(noPosition))
        assertEquals(noPosition, WalkRecordAddress.applyResolved(noPosition, noPosition, null, "주소"))
        assertNull(WalkRecordAddress.position(noPosition.copy(latitude = Double.NaN, longitude = 127.0)))
    }
}
