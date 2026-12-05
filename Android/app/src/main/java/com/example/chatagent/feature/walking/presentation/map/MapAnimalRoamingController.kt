package com.example.chatagent.feature.walking.presentation.map

import com.google.android.gms.maps.model.LatLng
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Moves the map animal between random destinations inside the user's local area. */
internal class MapAnimalRoamingController(
    private val radiusMeters: Double = ROAM_RADIUS_METERS,
    // A real-world walking pace is nearly motionless at zoom 16. A light
    // rabbit trot keeps geographic movement visible without teleporting.
    private val speedMetersPerSecond: Double = 5.0,
    private val random: Random = Random.Default
) {
    data class Snapshot(
        val position: LatLng,
        val bearingDegrees: Float,
        val isWalking: Boolean
    )

    private var center: LatLng? = null
    private var position: LatLng? = null
    private var target: LatLng? = null
    private var lastBearingDegrees = 0f
    private var pauseSeconds = 0.0
    private var lastUpdateNanos = 0L

    fun update(newCenter: LatLng, nowNanos: Long): Snapshot {
        moveAreaTo(newCenter)

        val current = position ?: newCenter.also { position = it }
        val elapsedSeconds = if (lastUpdateNanos == 0L) {
            0.0
        } else {
            ((nowNanos - lastUpdateNanos).coerceAtLeast(0L) / 1_000_000_000.0)
                .coerceAtMost(0.1)
        }
        lastUpdateNanos = nowNanos

        if (pauseSeconds > 0.0) {
            pauseSeconds = (pauseSeconds - elapsedSeconds).coerceAtLeast(0.0)
            return Snapshot(current, lastBearingDegrees, false)
        }

        val destination = target ?: randomDestination(newCenter).also { target = it }
        val remainingMeters = distanceMeters(current, destination)
        val stepMeters = speedMetersPerSecond * elapsedSeconds
        lastBearingDegrees = bearingDegrees(current, destination)

        if (remainingMeters <= stepMeters.coerceAtLeast(0.05)) {
            position = destination
            target = null
            pauseSeconds = 1.5 + random.nextDouble() * 3.5
            return Snapshot(destination, lastBearingDegrees, false)
        }

        val next = interpolate(current, destination, stepMeters / remainingMeters)
        position = next
        return Snapshot(next, lastBearingDegrees, true)
    }

    private fun moveAreaTo(newCenter: LatLng) {
        val previousCenter = center
        if (previousCenter == null) {
            center = newCenter
            position = newCenter
            return
        }
        if (previousCenter == newCenter) return

        val latitudeDelta = newCenter.latitude - previousCenter.latitude
        val longitudeDelta = newCenter.longitude - previousCenter.longitude
        position = position?.let {
            LatLng(it.latitude + latitudeDelta, it.longitude + longitudeDelta)
        }
        target = target?.let {
            LatLng(it.latitude + latitudeDelta, it.longitude + longitudeDelta)
        }
        center = newCenter
    }

    private fun randomDestination(origin: LatLng): LatLng {
        // sqrt gives an even distribution over the circle instead of crowding its center.
        val distance = radiusMeters * sqrt(random.nextDouble())
        val bearing = random.nextDouble() * 360.0
        return destinationPoint(origin, distance, bearing)
    }

    private fun destinationPoint(origin: LatLng, distanceMeters: Double, bearingDegrees: Double): LatLng {
        val angularDistance = distanceMeters / EARTH_RADIUS_METERS
        val bearing = Math.toRadians(bearingDegrees)
        val latitude = Math.toRadians(origin.latitude)
        val longitude = Math.toRadians(origin.longitude)
        val destinationLatitude = asin(
            sin(latitude) * cos(angularDistance) +
                cos(latitude) * sin(angularDistance) * cos(bearing)
        )
        val destinationLongitude = longitude + atan2(
            sin(bearing) * sin(angularDistance) * cos(latitude),
            cos(angularDistance) - sin(latitude) * sin(destinationLatitude)
        )
        return LatLng(Math.toDegrees(destinationLatitude), Math.toDegrees(destinationLongitude))
    }

    private fun interpolate(start: LatLng, end: LatLng, ratio: Double): LatLng {
        val boundedRatio = ratio.coerceIn(0.0, 1.0)
        return LatLng(
            start.latitude + (end.latitude - start.latitude) * boundedRatio,
            start.longitude + (end.longitude - start.longitude) * boundedRatio
        )
    }

    private fun bearingDegrees(start: LatLng, end: LatLng): Float {
        val startLatitude = Math.toRadians(start.latitude)
        val endLatitude = Math.toRadians(end.latitude)
        val longitudeDelta = Math.toRadians(end.longitude - start.longitude)
        val y = sin(longitudeDelta) * cos(endLatitude)
        val x = cos(startLatitude) * sin(endLatitude) -
            sin(startLatitude) * cos(endLatitude) * cos(longitudeDelta)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    internal fun distanceFromCenterMeters(): Double {
        val currentCenter = center ?: return 0.0
        val currentPosition = position ?: return 0.0
        return distanceMeters(currentCenter, currentPosition)
    }

    private fun distanceMeters(first: LatLng, second: LatLng): Double {
        val firstLatitude = Math.toRadians(first.latitude)
        val secondLatitude = Math.toRadians(second.latitude)
        val latitudeDelta = secondLatitude - firstLatitude
        val longitudeDelta = Math.toRadians(second.longitude - first.longitude)
        val haversine = sin(latitudeDelta / 2).pow(2) +
            cos(firstLatitude) * cos(secondLatitude) * sin(longitudeDelta / 2).pow(2)
        return EARTH_RADIUS_METERS * 2 * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
    }

    companion object {
        const val ROAM_RADIUS_METERS = 100.0
        private const val EARTH_RADIUS_METERS = 6_371_008.8
    }
}
