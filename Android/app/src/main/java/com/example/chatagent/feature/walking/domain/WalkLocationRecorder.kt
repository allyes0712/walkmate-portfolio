package com.example.chatagent.feature.walking.domain

import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.google.android.gms.maps.model.LatLng

/**
 * Applies location samples to a walk without owning Android callbacks or a clock.
 *
 * One recorder belongs to one tracker. A new recording segment discards its previous
 * baseline so neither a cached fix nor movement during a pause adds route distance.
 * [bearingBetween] keeps the platform's bearing calculation outside this state machine.
 */
internal class WalkLocationRecorder(
    private val bearingBetween: (WalkLocationPolicy.Fix, WalkLocationPolicy.Fix) -> Float
) {
    data class Sample(
        val fix: WalkLocationPolicy.Fix,
        val recordedAtEpochMs: Long,
        val bearingDegrees: Float? = null,
        val elapsedRealtimeNanos: Long = fix.elapsedMillis * 1_000_000L
    )

    private var lastSample: Sample? = null
    private var segmentStartedAtElapsedMillis: Long? = null

    /** Returns whether the location already shown is recent enough to keep on screen. */
    fun startSegment(nowElapsedMillis: Long): Boolean {
        val hasFreshDisplayLocation = lastSample?.let {
            nowElapsedMillis - it.fix.elapsedMillis in 0L..5_000L
        } == true
        lastSample = null
        segmentStartedAtElapsedMillis = nowElapsedMillis
        return hasFreshDisplayLocation
    }

    fun reset() {
        lastSample = null
        segmentStartedAtElapsedMillis = null
    }

    fun isMotionStale(nowEpochMillis: Long): Boolean =
        nowEpochMillis - (lastSample?.recordedAtEpochMs ?: 0L) > 3_500L

    fun apply(state: WalkState, sample: Sample, nowElapsedMillis: Long): WalkState {
        if (state.isSimulating) return state
        val previous = lastSample
        val decision = WalkLocationPolicy.evaluate(previous?.fix, sample.fix, nowElapsedMillis)
        if (decision.implausibleMotion) {
            return state.copy(currentSpeedMps = 0f, isMoving = false)
        }
        if (!decision.display) return state

        var distance = 0f
        var bearing = state.bearingDegrees
        var speed = sample.fix.speedMps?.takeIf { it.isFinite() && it >= 0f } ?: 0f
        var isMoving: Boolean
        if (previous != null) {
            distance = decision.distanceMeters
            val elapsedMillis = (sample.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / 1_000_000L
            // Some GPS providers omit speed even while the device is moving.
            if (speed <= 0f && elapsedMillis in 400L..10_000L) {
                speed = (distance / (elapsedMillis / 1_000.0)).toFloat()
            }
            if (distance > 1.2f) bearing = bearingBetween(previous.fix, sample.fix)
            isMoving = distance > 1.2f || speed >= 0.25f
        } else {
            if (sample.bearingDegrees != null && speed >= 0.25f) bearing = sample.bearingDegrees
            isMoving = speed >= 0.25f
        }
        if (!isMoving || speed < 0.25f) speed = 0f

        val plausibleSpeed = WalkLocationPolicy.isPlausibleSpeed(speed)
        if (!plausibleSpeed) {
            speed = 0f
            isMoving = false
        }

        val isRecording = state.isTrackingActive && !state.isPaused
        val acquiredAfterStart = segmentStartedAtElapsedMillis?.let {
            sample.fix.elapsedMillis >= it
        } ?: true
        if (decision.record && plausibleSpeed && (!isRecording || acquiredAfterStart)) {
            lastSample = sample
        }
        val shouldRecord = isRecording && acquiredAfterStart && decision.record && plausibleSpeed
        val position = LatLng(sample.fix.latitude, sample.fix.longitude)
        return state.copy(
            currentPosition = position,
            // 정지 중에도 새 GPS 측정값은 공유하되, 일시정지·시작 전 좌표는 전송하지 않는다.
            liveFix = if (isRecording && acquiredAfterStart && plausibleSpeed && !state.isFinishing)
                LiveWalkFix(position, sample.recordedAtEpochMs) else null,
            hasAccurateLocation = true,
            routePoints = if (shouldRecord) state.routePoints + position else state.routePoints,
            routePointTimings = if (shouldRecord) {
                state.routePointTimings + RoutePointTiming(
                    recordedAtEpochMs = sample.recordedAtEpochMs,
                    elapsedRealtimeMs = sample.fix.elapsedMillis,
                    speedMps = speed,
                    accuracyMeters = sample.fix.accuracyMeters.takeIf { it.isFinite() && it >= 0f }
                )
            } else state.routePointTimings,
            totalDistanceMeters = if (shouldRecord) state.totalDistanceMeters + distance else state.totalDistanceMeters,
            bearingDegrees = bearing,
            currentSpeedMps = if (state.isPaused) 0f else speed,
            isMoving = if (state.isPaused) false else isMoving
        )
    }
}
