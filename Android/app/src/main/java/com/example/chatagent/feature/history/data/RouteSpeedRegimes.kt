package com.example.chatagent.feature.history.data

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.history.domain.WalkSpeedClassification
import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

/** Walking/nonwalking classification used by moving_analysis. */
object RouteSpeedRegimes {
    private const val WINDOW_MS = 60_000L
    internal const val SPARSE_GAP_MS = 45_000L
    private const val WALK_FAST_BRIDGE_MS = 120_000L
    private const val SOURCE = "fixed_walk_fast_10_kmh"
    private data class Window(val start: Long, val end: Long, val speed: Double, val sparse: Boolean,
                              val unobserved: Boolean, var regime: String = "")
    private data class RouteWindows(val times: List<Long>, val windows: List<Window>)

    fun classify(records: List<HistoryItem>): Map<String, List<RouteSubRoute>> =
        records.mapNotNull { item -> classify(item)?.let { item.id to it } }.toMap()

    /** 시각이 없는 옛 경로에서는 자동 판정만 제거하고 가져온 수동 구간은 보존한다. */
    internal fun subRoutesForStorage(item: HistoryItem): List<RouteSubRoute> =
        classify(item) ?: item.subRoutes.filterNot { it.classificationSource in automaticSources }

    private val automaticSources = setOf("timestamp_window_kde", "fixed_window_fallback", SOURCE)

    internal fun classify(item: HistoryItem): List<RouteSubRoute>? {
        val route = windowsFor(item) ?: return null
        route.windows.forEach { window ->
            window.regime = when {
                window.unobserved -> "unknown"
                WalkSpeedClassification.isFast(window.speed) -> "fast"
                else -> "slow"
            }
        }
        bridgeShortSlowGaps(route.windows)
        return subRoutes(route)
    }

    private fun bridgeShortSlowGaps(windows: List<Window>) {
        // Only original fast windows anchor a bridge. A slow tail stays slow.
        val anchors = windows.indices.filter { windows[it].regime == "fast" }
        for ((left, right) in anchors.zipWithNext()) {
            if (windows[right].start - windows[left].end <= WALK_FAST_BRIDGE_MS &&
                (left + 1 until right).none { windows[it].unobserved }) {
                for (index in left + 1 until right) windows[index].regime = "fast"
            }
        }
    }

    private fun windowsFor(item: HistoryItem): RouteWindows? {
        val points = item.routePoints
        if (points.size < 2 || item.routePointTimings.size < points.size) return null
        val timings = points.indices.map { item.routePointTimings[it] ?: return null }
        val times = timings.map { it.recordedAtEpochMs }
        if (times.zipWithNext().any { (a, b) -> b <= a }) return null
        val duration = times.last() - times.first()
        if (duration <= 0 || duration / WINDOW_MS > 10_000) return null
        val distances = points.zipWithNext(::distance)
        if (distances.any { !it.isFinite() }) return null
        val windows = mutableListOf<Window>()
        var start = times.first()
        // 앞선 창에서 끝난 GPS 구간은 건너뛰고, 경계에 걸친 구간만 다음 창으로 이어 계산한다.
        var segment = 0
        while (start < times.last()) {
            val end = start + minOf(WINDOW_MS, times.last() - start)
            var covered = 0.0
            var sparse = 0.0
            var unobserved = 0.0
            while (segment < distances.size && times[segment] < end) {
                val index = segment
                val left = maxOf(start, times[index])
                val right = minOf(end, times[index + 1])
                val fraction = (right - left).toDouble() / (times[index + 1] - times[index])
                covered += distances[index] * fraction
                if (times[index + 1] - times[index] > SPARSE_GAP_MS) sparse += (right - left).toDouble()
                if (times[index + 1] - times[index] > WalkSpeedClassification.MAX_OBSERVED_GAP_MS)
                    unobserved += (right - left).toDouble()
                if (times[index + 1] > end) break
                segment++
            }
            val speed = (covered / ((end - start) / 1_000.0) * 1_000).roundToInt() / 1_000.0
            windows += Window(start, end, speed, sparse / (end - start) >= 0.5,
                unobserved / (end - start) >= 0.5)
            start = end
        }
        return RouteWindows(times, windows)
    }

    private fun subRoutes(route: RouteWindows): List<RouteSubRoute> {
        val result = mutableListOf<RouteSubRoute>()
        var first = 0
        val windows = route.windows
        for (endIndex in 1..windows.size) {
            if (endIndex < windows.size && windows[endIndex].regime == windows[first].regime) continue
            val run = windows.subList(first, endIndex)
            if (run.first().regime != "unknown") result += RouteSubRoute(
                speedRegime = run.first().regime,
                startPosition = position(route.times, run.first().start),
                endPosition = position(route.times, run.last().end),
                startEpochMs = run.first().start,
                endEpochMs = run.last().end,
                windowCount = run.size,
                sparseWindowCount = run.count { it.sparse },
                classificationSource = SOURCE
            )
            first = endIndex
        }
        return result
    }

    private fun position(times: List<Long>, time: Long): Double {
        if (time <= times.first()) return 0.0
        if (time >= times.last()) return (times.size - 1).toDouble()
        val index = times.binarySearch(time).let { if (it >= 0) it else -it - 2 }
        return index + (time - times[index]).toDouble() / (times[index + 1] - times[index])
    }

    private fun distance(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val arc = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 2 * 6_371_008.8 * asin(sqrt(arc.coerceIn(0.0, 1.0)))
    }
}
