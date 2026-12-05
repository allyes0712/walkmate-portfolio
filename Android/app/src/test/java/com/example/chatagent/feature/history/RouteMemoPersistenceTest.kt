package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.data.storage.RouteMemoJsonCodec
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.chat.retrieval.HistorySearchTextBuilder
import com.example.chatagent.feature.chat.prompt.HistoryPromptContextBuilder
import com.example.chatagent.feature.history.presentation.map.engine.routeMemosToGeoJson
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class RouteMemoPersistenceTest {
    private val memo = RouteMemo("footprint", 37.5, 127.0, "그늘이 많고 벤치가 있어요.\n잠시 쉬기 좋아요.", 1234L)
    private val record = HistoryItem(id = "walk", note = "원래 산책 메모", isWalkRecord = true,
        routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.6, 127.1)), routeMemos = listOf(memo))

    @Test fun backupAndRoomCodecPreserveCoordinateTextIdentityAndTimestamp() {
        assertEquals(listOf(memo), RouteMemoJsonCodec.decode(RouteMemoJsonCodec.encode(listOf(memo))))
        val restored = HistoryJsonCodec().decode(HistoryJsonCodec().encode(listOf(record))).single()
        assertEquals(record.routeMemos, restored.routeMemos)
        assertEquals(record.note, restored.note)
        assertEquals(record.routePoints, restored.routePoints)
    }

    @Test fun oldRecordsWithoutAnnotationsRemainReadable() {
        assertTrue(HistoryJsonCodec().decode("""[{"id":"legacy"}]""").single().routeMemos.isEmpty())
        assertTrue(RouteMemoJsonCodec.decode(null).isEmpty())
    }

    @Test fun invalidCoordinatesAndMalformedAnnotationsAreRejected() {
        assertTrue(runCatching { memo.copy(latitude = Double.NaN) }.isFailure)
        assertTrue(runCatching { memo.copy(text = " ") }.isFailure)
        assertTrue(runCatching { HistoryJsonCodec().decode("""[{"routeMemos":"broken"}]""") }.isFailure)
        assertTrue(runCatching { RouteMemoJsonCodec.decode("""[{"id":"bad"}]""") }.isFailure)
    }

    @Test fun routeObservationIsSearchableAndIncludedInChatRouteInformation() {
        val search = HistorySearchTextBuilder.build(record)
        assertTrue(search.note!!.contains("벤치"))
        assertTrue(search.note!!.contains("원래 산책 메모"))
        val context = HistoryPromptContextBuilder.build(listOf(record), "벤치")!!
        assertTrue(context.contains("route_location_memos"))
        assertTrue(context.contains("37.500000, 127.000000"))
        assertTrue(context.contains("벤치"))
    }

    @Test fun markerCoordinatesAndClickIdentityBelongToTheirRoute() {
        val feature = routeMemosToGeoJson(listOf(SelectedHistoryRoute(record.id, record.routePoints, 0, listOf(memo))))
            .features()!!.single()
        assertEquals("walk", feature.getStringProperty("recordId"))
        assertEquals(memo.id, feature.getStringProperty("memoId"))
        val point = feature.geometry() as org.maplibre.geojson.Point
        assertEquals(memo.latitude, point.latitude(), 0.0)
        assertEquals(memo.longitude, point.longitude(), 0.0)
    }
}
