package com.example.chatagent.feature.sharing

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.domain.LiveWalkFix
import com.example.chatagent.feature.walking.domain.WalkState
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveWalkSharingTest {
    private val friend = WalkFriend("friend", "별")
    private val point = LatLng(37.5, 127.0)
    private val initial = WalkState(isTrackingActive = true, recordId = "walk")

    private class Publisher : LiveLocationPublisher {
        val opened = mutableListOf<WalkFriend>()
        val sent = mutableListOf<LiveWalkFix>()
        val closed = mutableListOf<String>()
        var opening: CompletableDeferred<Unit>? = null
        override suspend fun open(friend: WalkFriend): String {
            opened += friend
            opening?.await()
            return "session-${opened.size}"
        }
        override suspend fun publish(session: String, fix: LiveWalkFix) { sent += fix }
        override suspend fun close(session: String) { closed += session }
    }

    @Test fun onlyFreshFixesFromConsentingActiveWalkAreSent() = runTest {
        val api = Publisher()
        val walk = MutableStateFlow(initial.copy(liveFix = LiveWalkFix(point, 99_999L)))
        val clock = { 100_000L + testScheduler.currentTime }
        val sharing = LiveWalkSharing(api, walk, {}, backgroundScope, clock)
        runCurrent()
        assertTrue(api.opened.isEmpty())
        sharing.start(friend)
        runCurrent()
        assertTrue(api.sent.isEmpty())
        walk.value = initial.copy(liveFix = LiveWalkFix(point, clock() - 60_000))
        advanceTimeBy(3_001)
        assertTrue(api.sent.isEmpty())
        val fresh = LiveWalkFix(point, clock())
        walk.value = initial.copy(liveFix = fresh)
        advanceTimeBy(6_001)
        assertEquals(listOf(fresh), api.sent)
        walk.value = walk.value.copy(isPaused = true)
        runCurrent()
        assertNull(sharing.target.value)
        assertEquals(listOf("session-1"), api.closed)
        walk.value = initial.copy(liveFix = LiveWalkFix(point, clock()))
        advanceTimeBy(6_001)
        assertEquals(1, api.opened.size)
        assertEquals(1, api.sent.size)
    }

    @Test fun endingWalkDuringOpenClosesLateSessionWithoutPublishing() = runTest {
        val api = Publisher().apply { opening = CompletableDeferred() }
        val walk = MutableStateFlow(initial.copy(liveFix = LiveWalkFix(point, 100_000)))
        val sharing = LiveWalkSharing(api, walk, {}, backgroundScope) { 100_000L }
        sharing.start(friend)
        runCurrent()
        walk.value = WalkState()
        runCurrent()
        api.opening!!.complete(Unit)
        runCurrent()
        assertEquals(listOf("session-1"), api.closed)
        assertTrue(api.sent.isEmpty())
        assertNull(sharing.target.value)
    }

    @Test fun legacyRoutesRetainBothEndsAndSendOnlyDisclosedFields() {
        val points = List(10_000) { LatLng(37.0, 127.0 + it / 100_000.0) }
        val record = HistoryItem(id = "old/id", routePoints = points, note = "비공개", photoPath = "/private.jpg")
        val payload = record.sharedPayload()
        assertEquals(setOf("timestamp", "meters", "seconds", "points"), payload.keys().asSequence().toSet())
        val route = payload.getJSONArray("points")
        assertEquals(8192, route.length())
        assertEquals(points.first().longitude, route.getJSONArray(0).getDouble(1), 0.0)
        assertEquals(points.last().longitude, route.getJSONArray(route.length() - 1).getDouble(1), 0.0)
        assertEquals(0, HistoryItem().sharedPayload().getJSONArray("points").length())
        val single = HistoryItem(latitude = 37.5, longitude = 127.0)
        assertTrue(single.canShareMovement)
        assertEquals(37.5, single.sharedPayload().getJSONArray("points").getJSONArray(0).getDouble(0), 0.0)
    }
}
