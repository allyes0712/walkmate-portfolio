package com.example.chatagent.feature.walking

import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.walking.domain.WalkLocationPolicy
import com.example.chatagent.feature.walking.domain.WalkLocationRecorder
import com.example.chatagent.feature.walking.domain.WalkState
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkLocationRecorderTest {
    private val recorder = WalkLocationRecorder { _, _ -> 45f }

    @Test
    fun latePreStartFixCanDisplayButCannotBecomeRouteBaseline() {
        val beforeStart = recorder.apply(WalkState(), sample(98_000L), 98_000L)
        assertTrue(recorder.startSegment(100_000L))

        val lateFix = sample(99_000L, latitude = 37.0001)
        val waiting = recorder.apply(beforeStart.copy(isTrackingActive = true), lateFix, 101_000L)
        assertEquals(LatLng(37.0001, 127.0), waiting.currentPosition)
        assertTrue(waiting.routePoints.isEmpty())
        assertTrue(waiting.routePointTimings.isEmpty())
        assertEquals(null, waiting.liveFix)

        // A distant first real fix must not be rejected against the old location or
        // connected to it. It establishes the route without charging any distance.
        val first = recorder.apply(waiting, sample(102_000L, latitude = 38.0), 102_000L)
        assertEquals(listOf(LatLng(38.0, 127.0)), first.routePoints)
        assertEquals(0f, first.totalDistanceMeters, 0f)
        assertEquals(1, first.routePointTimings.size)
        assertEquals(102_000L, first.routePointTimings.single()?.elapsedRealtimeMs)
    }

    @Test
    fun firstPointSetsBaselineAndSubsequentMovementKeepsTimingsAligned() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(WalkState(isTrackingActive = true), sample(100_000L), 100_000L)
        assertEquals(0f, first.totalDistanceMeters, 0f)

        val moved = recorder.apply(first, sample(104_000L, latitude = 37.00005), 104_000L)
        assertTrue(moved.totalDistanceMeters in 5f..6f)
        assertTrue(moved.currentSpeedMps in 1.2f..1.5f)
        assertTrue(moved.isMoving)
        assertEquals(45f, moved.bearingDegrees, 0f)
        assertEquals(moved.routePoints.size, moved.routePointTimings.size)
        assertEquals(104_000L, moved.routePointTimings.last()?.elapsedRealtimeMs)
        assertEquals(1_104_000L, moved.routePointTimings.last()?.recordedAtEpochMs)
        assertEquals(5f, moved.routePointTimings.last()?.accuracyMeters)
    }

    @Test
    fun pauseUpdatesDisplayAndResumeEstablishesNewBaselineWithoutAddingPauseDistance() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(WalkState(isTrackingActive = true), sample(100_000L), 100_000L)
        val moving = recorder.apply(first, sample(104_000L, latitude = 37.00005), 104_000L)
        val paused = recorder.apply(
            moving.copy(isPaused = true),
            sample(110_000L, latitude = 37.0002, speedMps = 2f),
            110_000L
        )
        assertEquals(LatLng(37.0002, 127.0), paused.currentPosition)
        assertEquals(moving.routePoints, paused.routePoints)
        assertEquals(moving.totalDistanceMeters, paused.totalDistanceMeters, 0f)
        assertEquals(0f, paused.currentSpeedMps, 0f)
        assertFalse(paused.isMoving)
        assertEquals(null, paused.liveFix)

        recorder.startSegment(120_000L)
        val resumed = recorder.apply(paused.copy(isPaused = false), sample(120_000L, latitude = 38.0), 120_000L)
        assertEquals(moving.totalDistanceMeters, resumed.totalDistanceMeters, 0f)
        assertEquals(moving.routePoints + LatLng(38.0, 127.0), resumed.routePoints)
    }

    @Test
    fun recoveredSessionKeepsSavedRouteAndMetadataWhenLocationRestarts() {
        val savedRoute = listOf(LatLng(37.0, 127.0))
        val savedTiming = RoutePointTiming(50_000L, 40_000L, 1f, 5f)
        val recovered = WalkState(
            isTrackingActive = true,
            isPaused = true,
            needsResumeConfirmation = true,
            wasRecovered = true,
            routePoints = savedRoute,
            routePointTimings = listOf(savedTiming),
            totalDistanceMeters = 42f,
            recordId = "recovered-walk",
            durationSeconds = 123L,
            liveStepCount = 64L,
            memo = "Keep this note"
        )
        recorder.reset()
        val waiting = recorder.apply(recovered, sample(99_000L), 99_000L)
        assertEquals(savedRoute, waiting.routePoints)
        recorder.startSegment(100_000L)
        val resumed = recorder.apply(
            waiting.copy(isPaused = false, needsResumeConfirmation = false),
            sample(100_000L, latitude = 38.0),
            100_000L
        )
        assertEquals(savedRoute + LatLng(38.0, 127.0), resumed.routePoints)
        assertEquals(savedTiming, resumed.routePointTimings.first())
        assertEquals(42f, resumed.totalDistanceMeters, 0f)
        assertEquals("recovered-walk", resumed.recordId)
        assertEquals(123L, resumed.durationSeconds)
        assertEquals(64L, resumed.liveStepCount)
        assertEquals("Keep this note", resumed.memo)
        assertTrue(resumed.wasRecovered)
    }

    @Test
    fun simulationIgnoresDeviceLocationWithoutUpdatingItsBaseline() {
        val simulated = WalkState(isTrackingActive = true, isSimulating = true, currentSpeedMps = 1.3f)
        assertSame(simulated, recorder.apply(simulated, sample(100_000L), 100_000L))
        assertFalse(recorder.startSegment(101_000L))
    }

    @Test
    fun rejectedFixLeavesRouteIntactAndImplausibleMotionClearsSpeed() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(
            WalkState(isTrackingActive = true),
            sample(100_000L, speedMps = 2f),
            100_000L
        )
        assertSame(first, recorder.apply(first, sample(99_000L), 101_000L))
        val jump = recorder.apply(first, sample(102_000L, latitude = 38.0), 102_000L)
        assertEquals(first.routePoints, jump.routePoints)
        assertEquals(first.currentPosition, jump.currentPosition)
        assertEquals(0f, jump.currentSpeedMps, 0f)
        assertFalse(jump.isMoving)
    }

    @Test
    fun impossibleReportedSpeedDoesNotReplaceTheAcceptedBaseline() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(WalkState(isTrackingActive = true), sample(100_000L), 100_000L)
        val invalid = recorder.apply(first, sample(102_000L, latitude = 37.00003, speedMps = 150f), 102_000L)
        assertEquals(first.routePoints, invalid.routePoints)
        assertEquals(0f, invalid.currentSpeedMps, 0f)
        assertFalse(invalid.isMoving)

        val next = recorder.apply(invalid, sample(104_000L, latitude = 37.00005), 104_000L)
        assertTrue(next.totalDistanceMeters in 5f..6f)
        assertTrue(next.currentSpeedMps in 1.2f..1.5f)
        assertEquals(2, next.routePoints.size)
    }

    @Test
    fun speedUsesOriginalNanosecondDeltaWhileSavedTimingUsesMilliseconds() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(
            WalkState(isTrackingActive = true),
            sample(100_000L).copy(elapsedRealtimeNanos = 100_000_900_000L),
            100_000L
        )
        val moved = recorder.apply(
            first,
            sample(104_000L, latitude = 37.00005).copy(elapsedRealtimeNanos = 104_000_100_000L),
            104_000L
        )
        assertEquals(moved.totalDistanceMeters / 3.999f, moved.currentSpeedMps, 0.000001f)
        assertEquals(104_000L, moved.routePointTimings.last()?.elapsedRealtimeMs)
    }

    @Test
    fun freshDisplayThresholdAndResetDoNotReusePreviousSessionBaseline() {
        recorder.apply(WalkState(), sample(100_000L), 100_000L)
        assertTrue(recorder.startSegment(105_000L))
        recorder.apply(WalkState(), sample(110_000L), 110_000L)
        assertFalse(recorder.startSegment(115_001L))
        recorder.apply(WalkState(), sample(120_000L), 120_000L)
        recorder.reset()
        assertFalse(recorder.startSegment(121_000L))
    }

    @Test
    fun displayOnlyJitterDoesNotKeepOldMotionAlive() {
        recorder.startSegment(100_000L)
        val first = recorder.apply(WalkState(isTrackingActive = true), sample(100_000L), 100_000L)
        val jitter = recorder.apply(first, sample(104_000L, latitude = 37.000005), 104_000L)
        assertEquals(first.routePoints, jitter.routePoints)
        // A stationary friend's fresh GPS fix is shareable without lengthening their route.
        assertEquals(1_104_000L, jitter.liveFix?.recordedAtMillis)
        assertFalse(recorder.isMotionStale(1_103_500L))
        assertTrue(recorder.isMotionStale(1_104_000L))
    }

    private fun sample(
        elapsedMillis: Long,
        latitude: Double = 37.0,
        speedMps: Float? = null
    ) = WalkLocationRecorder.Sample(
        fix = WalkLocationPolicy.Fix(latitude, 127.0, 5f, elapsedMillis, speedMps),
        recordedAtEpochMs = 1_000_000L + elapsedMillis
    )
}
