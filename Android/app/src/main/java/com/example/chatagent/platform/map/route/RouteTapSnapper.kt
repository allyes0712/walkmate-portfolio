package com.example.chatagent.platform.map.route

import kotlin.math.hypot

data class RouteScreenPoint(val x: Double, val y: Double)
data class RouteTapSnap(val segmentIndex: Int, val fraction: Double, val distancePixels: Double)

/** Screen-space tolerance stays usable at every zoom and camera bearing. */
object RouteTapSnapper {
    fun snap(points: List<RouteScreenPoint>, tap: RouteScreenPoint, radius: Double): RouteTapSnap? {
        var nearest: RouteTapSnap? = null
        var bestDistance = radius
        for (index in 0 until points.lastIndex) {
            val a = points[index]
            val b = points[index + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lengthSquared = dx * dx + dy * dy
            val fraction = if (lengthSquared == 0.0) 0.0 else
                (((tap.x - a.x) * dx + (tap.y - a.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val distance = hypot(tap.x - a.x - fraction * dx, tap.y - a.y - fraction * dy)
            if (distance.isFinite() && distance <= bestDistance) {
                bestDistance = distance
                nearest = RouteTapSnap(index, fraction, distance)
            }
        }
        return nearest
    }
}
