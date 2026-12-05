package com.example.chatagent.feature.map.domain

import kotlin.math.hypot
import kotlin.math.max

/** Euclidean OPTICS with scikit-learn's xi extraction rules (xi=0.10). */
internal object OpticsXi {
    data class Point(val x: Double, val y: Double)
    private data class DownArea(val start: Int, val end: Int, var mib: Double = 0.0)

    fun labels(points: List<Point>, minClusterSize: Int, maxEps: Double,
               minSamples: Int = 5, xi: Double = 0.10): IntArray {
        val n = points.size
        if (n < max(minSamples, minClusterSize)) return IntArray(n) { -1 }
        val core = DoubleArray(n) { i ->
            val distances = DoubleArray(n) { j -> distance(points[i], points[j]) }
            distances.sort()
            distances[minSamples - 1].takeIf { it <= maxEps } ?: Double.POSITIVE_INFINITY
        }
        val reach = DoubleArray(n) { Double.POSITIVE_INFINITY }
        val predecessor = IntArray(n) { -1 }
        val processed = BooleanArray(n)
        val order = IntArray(n)
        for (step in 0 until n) {
            var next = -1
            for (i in 0 until n) if (!processed[i] &&
                (next < 0 || reach[i] < reach[next])) next = i
            processed[next] = true
            order[step] = next
            if (!core[next].isFinite()) continue
            for (i in 0 until n) {
                if (processed[i]) continue
                val d = distance(points[next], points[i])
                if (d > maxEps) continue
                val candidate = max(d, core[next])
                if (candidate < reach[i]) {
                    reach[i] = candidate
                    predecessor[i] = next
                }
            }
        }
        val plot = DoubleArray(n + 1) { if (it == n) Double.POSITIVE_INFINITY else reach[order[it]] }
        val steepUp = BooleanArray(n)
        val steepDown = BooleanArray(n)
        val up = BooleanArray(n)
        val down = BooleanArray(n)
        val complement = 1.0 - xi
        for (i in 0 until n) {
            val ratio = plot[i] / plot[i + 1]
            steepUp[i] = ratio <= complement
            steepDown[i] = ratio >= 1.0 / complement
            up[i] = ratio < 1.0
            down[i] = ratio > 1.0
        }
        val areas = mutableListOf<DownArea>()
        val clusters = mutableListOf<Pair<Int, Int>>()
        var cursor = 0
        var mib = 0.0
        for (steepIndex in 0 until n) {
            if (!steepUp[steepIndex] && !steepDown[steepIndex]) continue
            if (steepIndex < cursor) continue
            for (i in cursor..steepIndex) mib = max(mib, plot[i])
            areas.removeAll { mib.isInfinite() || mib > plot[it.start] * complement }
            areas.forEach { it.mib = max(it.mib, mib) }
            if (steepDown[steepIndex]) {
                val end = extend(steepDown, up, steepIndex, minSamples)
                areas += DownArea(steepIndex, end)
                cursor = end + 1
                mib = plot[cursor]
                continue
            }
            val upEnd = extend(steepUp, down, steepIndex, minSamples)
            cursor = upEnd + 1
            mib = plot[cursor]
            val found = mutableListOf<Pair<Int, Int>>()
            for (area in areas) {
                var start = area.start
                var end = upEnd
                if (plot[end + 1] * complement < area.mib) continue
                val downMax = plot[area.start]
                if (downMax * complement >= plot[end + 1]) {
                    while (start < area.end && plot[start + 1] > plot[end + 1]) start++
                } else if (plot[end + 1] * complement >= downMax) {
                    while (end > steepIndex && plot[end - 1] > downMax) end--
                }
                // Predecessor correction from scikit-learn's xi extraction.
                while (start < end && plot[start] <= plot[end] &&
                    (start until end).none { predecessor[order[end]] == order[it] }) end--
                if (end - start + 1 < minClusterSize || start > area.end || end < steepIndex) continue
                found += start to end
            }
            clusters += found.asReversed()
        }
        val orderedLabels = IntArray(n) { -1 }
        var nextLabel = 0
        for ((start, end) in clusters) {
            if ((start..end).any { orderedLabels[it] >= 0 }) continue
            for (i in start..end) orderedLabels[i] = nextLabel
            nextLabel++
        }
        return IntArray(n) { -1 }.also { result ->
            for (i in 0 until n) result[order[i]] = orderedLabels[i]
        }
    }

    private fun extend(steep: BooleanArray, opposite: BooleanArray, start: Int, minSamples: Int): Int {
        var index = start
        var end = start
        var nonSteep = 0
        while (index < steep.size) {
            if (steep[index]) { nonSteep = 0; end = index }
            else if (!opposite[index]) {
                nonSteep++
                if (nonSteep > minSamples) break
            } else break
            index++
        }
        return end
    }

    private fun distance(a: Point, b: Point): Double = hypot(a.x - b.x, a.y - b.y)
}
