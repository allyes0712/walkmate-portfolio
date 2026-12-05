package com.example.chatagent.feature.walking.domain

import kotlin.math.*

/** Pure policy for route recording. Display fixes and recorded movement have different thresholds. */
internal object WalkLocationPolicy {
    /** Allows road and rail travel while rejecting implausible GPS jumps. */
    const val MAX_PLAUSIBLE_SPEED_MPS = 100f
    data class Fix(val latitude: Double, val longitude: Double, val accuracyMeters: Float,
                   val elapsedMillis: Long, val speedMps: Float? = null)
    data class Decision(val display: Boolean, val record: Boolean, val distanceMeters: Float = 0f,
                        val implausibleMotion: Boolean = false)

    fun isPlausibleSpeed(speedMps: Float): Boolean = speedMps.isFinite() && speedMps in 0f..MAX_PLAUSIBLE_SPEED_MPS

    fun evaluate(previous: Fix?, current: Fix, nowElapsedMillis: Long): Decision {
        if (!current.latitude.isFinite() || !current.longitude.isFinite() ||
            current.latitude !in -90.0..90.0 || current.longitude !in -180.0..180.0 ||
            !current.accuracyMeters.isFinite() || current.accuracyMeters !in 0f..35f ||
            nowElapsedMillis - current.elapsedMillis !in 0L..15_000L
        ) return Decision(false, false)
        if (current.speedMps != null && !isPlausibleSpeed(current.speedMps)) {
            return Decision(false, false, implausibleMotion = true)
        }
        if (previous == null) return Decision(true, true)
        val elapsed = current.elapsedMillis - previous.elapsedMillis
        if (elapsed <= 0L) return Decision(false, false)
        // After a long outage, establish a new baseline without inventing travelled distance.
        if (elapsed > 60_000L) return Decision(true, true)
        val distance = distance(previous, current)
        val accuracyAllowance = max(previous.accuracyMeters, current.accuracyMeters)
        val measuredSpeed = (distance - accuracyAllowance).coerceAtLeast(0f) / (elapsed / 1000f)
        if (measuredSpeed > MAX_PLAUSIBLE_SPEED_MPS ||
            (current.speedMps != null && measuredSpeed > current.speedMps + 8f)) {
            return Decision(false, false, implausibleMotion = true)
        }
        val minimumMovement = max(3f, max(previous.accuracyMeters, current.accuracyMeters) * 0.5f)
        return if (distance < minimumMovement) Decision(true, false)
        else Decision(true, true, distance)
    }

    private fun distance(a: Fix, b: Fix): Float {
        val lat = Math.toRadians(b.latitude - a.latitude)
        val lon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
            cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
        return (6_371_000 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))).toFloat()
    }
}
