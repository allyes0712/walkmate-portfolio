package com.example.chatagent.platform.map.route

import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 화면에 표시하는 경로의 짧은 GPS 좌우 흔들림만 완화한다.
 * 저장된 원본 좌표와 경로 빈도/식물 배치 계산에는 사용하지 않는다.
 */
object RoutePathSmoother {
    private const val DEFAULT_PASSES = 10
    private const val MAX_NEIGHBOR_DISTANCE_METERS = 45.0

    fun smoothForDisplay(
        points: List<LatLng>,
        passes: Int = DEFAULT_PASSES
    ): List<LatLng> {
        if (points.size < 3 || passes <= 0) return points

        var smoothed = points
        repeat(passes) {
            smoothed = smoothOnce(smoothed)
        }
        return smoothed
    }

    private fun smoothOnce(points: List<LatLng>): List<LatLng> {
        val result = ArrayList<LatLng>(points.size)
        result += points.first()

        for (index in 1 until points.lastIndex) {
            val previous = points[index - 1]
            val current = points[index]
            val next = points[index + 1]

            // 기록이 끊겼거나 좌표 간격이 큰 구간은 도로를 가로질러 보정하지 않는다.
            if (
                distanceMeters(previous, current) > MAX_NEIGHBOR_DISTANCE_METERS ||
                distanceMeters(current, next) > MAX_NEIGHBOR_DISTANCE_METERS
            ) {
                result += current
            } else {
                result += LatLng(
                    (previous.latitude + current.latitude * 2.0 + next.latitude) / 4.0,
                    (previous.longitude + current.longitude * 2.0 + next.longitude) / 4.0
                )
            }
        }

        result += points.last()
        return result
    }

    private fun distanceMeters(first: LatLng, second: LatLng): Double {
        val dLat = (first.latitude - second.latitude) * 111_000.0
        val meanLatitude = (first.latitude + second.latitude) / 2.0
        val dLng = (first.longitude - second.longitude) *
            111_000.0 * cos(Math.toRadians(meanLatitude))
        return hypot(dLat, dLng)
    }
}
