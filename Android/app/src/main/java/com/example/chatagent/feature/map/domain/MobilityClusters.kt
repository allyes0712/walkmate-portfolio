package com.example.chatagent.feature.map.domain

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.history.domain.displaySpeedSegments
import com.example.chatagent.feature.history.data.RouteSpeedRegimes
import com.example.chatagent.feature.history.data.alias.RouteAliasCellPlanner
import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

/** On-device port of moving_analysis/clustering's primary spatial clusters. */
internal object MobilityClusters {
    private const val EARTH = 6_371_008.8
    private const val STEP = 20.0
    private const val DEDUP = 10.0
    private const val WALK_MAX_EPS_M = 150.0
    private const val NONWALK_MAX_EPS_M = 450.0
    private const val NONWALK_DIAMETER_SCALE = 1.5
    private data class Sample(val point: OpticsXi.Point, val history: String)
    private data class Route(val regime: String,
                             val samples: List<Sample>, val lengthMeters: Double)
    private data class Representative(val point: OpticsXi.Point, val sources: List<Sample>)
    data class Cluster(val key: String,
                       val center: LatLng, val records: Set<String>, val days: Set<String>,
                       val capMeters: Double, val regime: String,
                       val radiusMeters: Double, val cellIds: Set<String>)

    fun analyze(records: List<HistoryItem>): List<Cluster> {
        val source = records.filter { it.routePoints.size >= 2 }
        val allPoints = source.flatMap { it.routePoints }
        if (allPoints.isEmpty()) return emptyList()
        val origin = LatLng(allPoints.map { it.latitude }.average(),
            allPoints.map { it.longitude }.average())
        val inferredSections = if (source.any { it.subRoutes.isEmpty() && it.routePointTimings.isNotEmpty() })
            RouteSpeedRegimes.classify(source) else emptyMap()
        val routes = makeRoutes(source, origin, inferredSections)
        if (routes.isEmpty()) return emptyList()
        val dates = records.associate { it.id to java.time.Instant.ofEpochMilli(it.timestamp)
            .atZone(java.time.ZoneId.of("Asia/Seoul")).toLocalDate().toString() }
        val result = mutableListOf<Cluster>()
        for ((regime, includedSpeeds) in listOf(
            "slow_medium" to setOf("slow"),
            "medium_fast" to setOf("fast")
        )) {
            val relevant = routes.filter { it.regime in includedSpeeds }
            val samples = relevant.flatMap { it.samples }
            val representatives = consolidate(samples)
            if (representatives.size < 50) continue
            val walking = regime == "slow_medium"
            val maxEps = if (walking) WALK_MAX_EPS_M else NONWALK_MAX_EPS_M
            val rawLabels = OpticsXi.labels(representatives.map { it.point }, 50, maxEps)
            val labels = if (walking) rawLabels else connectNearbyNonwalkingClusters(representatives, rawLabels)
            val longestRoute = relevant.maxOfOrNull(::routeExtent) ?: DEDUP
            val globalCap = max(DEDUP, if (walking) longestRoute else longestRoute * NONWALK_DIAMETER_SCALE)
            val regionCaps = if (walking) calibrateSlow(relevant, representatives, labels, globalCap)
                else emptyMap()
            for (raw in labels.filter { it >= 0 }.distinct().sorted()) {
                val selected = representatives.indices.filter { labels[it] == raw }
                val cap = regionCaps[raw] ?: globalCap
                val parts = capGroups(selected.map { representatives[it] }, cap)
                for ((piece, group) in parts.withIndex()) {
                    val key = "${regime}_1_${raw}_$piece"
                    result += cluster(group.flatMap { it.sources }, key, cap,
                        regime, origin, dates)
                }
            }
        }
        return result
    }

    private fun connectNearbyNonwalkingClusters(representatives: List<Representative>, labels: IntArray): IntArray {
        // Xi can split adjacent travel corridors even when their points are within maxEps.
        // Reconnect only supported clusters; the diameter cap below bounds their final size.
        val parent = labels.filter { it >= 0 }.distinct().associateWith { it }.toMutableMap()
        fun root(label: Int): Int {
            var current = label
            while (parent.getValue(current) != current) {
                current = parent.getValue(current)
            }
            return current
        }
        for (left in labels.indices) {
            if (labels[left] < 0) continue
            for (right in left + 1 until labels.size) {
                if (labels[right] < 0 || labels[left] == labels[right] ||
                    distance(representatives[left].point, representatives[right].point) > NONWALK_MAX_EPS_M) continue
                val a = root(labels[left])
                val b = root(labels[right])
                if (a != b) parent[max(a, b)] = min(a, b)
            }
        }
        return IntArray(labels.size) { index ->
            if (labels[index] < 0) -1 else root(labels[index])
        }
    }

    private fun routeExtent(route: Route): Double =
        if (route.regime == "slow") diameter(route.samples) else route.lengthMeters

    private fun makeRoutes(records: List<HistoryItem>, origin: LatLng,
                           inferredSections: Map<String, List<RouteSubRoute>>): List<Route> = buildList {
        for (record in records) {
            val points = record.routePoints
            val sections = record.subRoutes.ifEmpty {
                inferredSections[record.id] ?: record.displaySpeedSegments().ifEmpty {
                    if (record.routePointTimings.isNotEmpty()) return@ifEmpty emptyList()
                    listOf(RouteSubRoute("slow", 0.0, (points.size - 1).toDouble(),
                        0, 0, 0, 0, "unclassified_fallback"))
                }
            }
            for (section in sections) {
                val regime = when (section.speedRegime.lowercase()) {
                    "slow" -> "slow"
                    "medium", "fast" -> "fast" // Legacy saved medium routes are nonwalking.
                    else -> continue
                }
                val start = section.startPosition
                val end = section.endPosition
                if (start < 0 || end > points.lastIndex || end <= start) continue
                val path = buildList {
                    add(interpolate(points, start, origin))
                    for (i in floor(start).toInt() + 1 until ceil(end).toInt())
                        if (i in points.indices) add(project(points[i], origin))
                    add(interpolate(points, end, origin))
                }
                val sampled = resample(path).map { point -> Sample(point, record.id) }
                val length = path.zipWithNext().sumOf { (a, b) -> distance(a, b) }
                if (sampled.size >= 2) add(Route(regime, sampled, length))
            }
        }
    }

    private fun interpolate(points: List<LatLng>, position: Double, origin: LatLng): OpticsXi.Point {
        val start = floor(position).toInt().coerceIn(0, points.lastIndex - 1)
        val ratio = (position - start).coerceIn(0.0, 1.0)
        val a = project(points[start], origin)
        val b = project(points[start + 1], origin)
        return OpticsXi.Point(a.x + (b.x - a.x) * ratio, a.y + (b.y - a.y) * ratio)
    }

    private fun resample(points: List<OpticsXi.Point>): List<OpticsXi.Point> {
        val result = mutableListOf(points.first())
        var traversed = 0.0
        var target = STEP
        for ((a, b) in points.zipWithNext()) {
            val length = distance(a, b)
            if (length <= 1e-9) continue
            while (target <= traversed + length) {
                val t = (target - traversed) / length
                result += OpticsXi.Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                target += STEP
            }
            traversed += length
        }
        if (distance(result.last(), points.last()) > 1e-6) result += points.last()
        return result
    }

    /** Complete-link agglomeration, matching scipy's distance threshold rather than chain merging. */
    private fun consolidate(samples: List<Sample>): List<Representative> {
        val groups = mergeWithin(samples, DEDUP) { a, b -> distance(a.point, b.point) }
        return groups.map { members -> Representative(mean(members.map { it.point }), members) }
            .sortedWith(compareBy({ it.point.x }, { it.point.y }))
    }

    private fun capGroups(representatives: List<Representative>, cap: Double): List<List<Representative>> {
        // scipy.cluster.hierarchy.linkage(method="complete") uses nearest-neighbor
        // chains. In routes with duplicate points its tie resolution differs from a
        // global priority queue and changes the final diameter-cap partition.
        val n = representatives.size
        if (n < 2) return representatives.map(::listOf)
        val distances = Array(n) { DoubleArray(n) }
        for (a in 0 until n) for (b in a + 1 until n) {
            val d = representatives[a].sources.maxOf { x ->
                representatives[b].sources.maxOf { y -> distance(x.point, y.point) }
            }
            distances[a][b] = d
            distances[b][a] = d
        }
        val active = BooleanArray(n) { true }
        val members = Array(n) { mutableListOf(it) }
        val parent = IntArray(n) { it }
        fun root(index: Int): Int {
            var current = index
            while (parent[current] != current) current = parent[current]
            return current
        }
        val chain = mutableListOf<Int>()
        repeat(n - 1) {
            if (chain.isEmpty()) chain += active.indexOfFirst { it }
            var x: Int
            var y: Int
            var nearest: Double
            while (true) {
                x = chain.last()
                y = if (chain.size > 1) chain[chain.size - 2] else -1
                nearest = if (y >= 0) distances[x][y] else Double.POSITIVE_INFINITY
                for (i in 0 until n) if (active[i] && i != x && distances[x][i] < nearest) {
                    nearest = distances[x][i]
                    y = i
                }
                if (chain.size > 1 && y == chain[chain.size - 2]) break
                chain += y
            }
            chain.removeAt(chain.lastIndex)
            chain.removeAt(chain.lastIndex)
            if (x > y) { val swap = x; x = y; y = swap }
            if (nearest <= cap) parent[root(members[x].first())] = root(members[y].first())
            active[x] = false
            for (i in 0 until n) if (active[i] && i != y) {
                val d = max(distances[i][x], distances[i][y])
                distances[i][y] = d
                distances[y][i] = d
            }
            members[y].addAll(members[x])
            members[x].clear()
        }
        return representatives.indices.groupBy(::root).values.map { indices ->
            indices.map(representatives::get)
        }
    }

    private data class Edge(val a: Int, val b: Int, val distance: Double)
    private fun <T> mergeWithin(items: List<T>, threshold: Double,
                                distance: (T, T) -> Double): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val groups = items.mapIndexed { index, value -> index to mutableListOf(value) }.toMap().toMutableMap()
        val neighbors = items.indices.associateWith { mutableMapOf<Int, Double>() }.toMutableMap()
        val queue = java.util.PriorityQueue(compareBy<Edge>({ it.distance }, { it.a }, { it.b }))
        for (a in items.indices) for (b in a + 1 until items.size) {
            val d = distance(items[a], items[b])
            if (d <= threshold) {
                neighbors.getValue(a)[b] = d
                neighbors.getValue(b)[a] = d
                queue += Edge(a, b, d)
            }
        }
        while (queue.isNotEmpty()) {
            val edge = queue.remove()
            val a = edge.a
            val b = edge.b
            if (a !in groups || b !in groups || neighbors[a]?.get(b) != edge.distance) continue
            groups.getValue(a).addAll(groups.remove(b)!!)
            val aNeighbors = neighbors.getValue(a)
            val bNeighbors = neighbors.remove(b)!!
            aNeighbors.remove(b)
            for (other in (aNeighbors.keys + bNeighbors.keys).toSet()) {
                if (other == a || other == b || other !in groups) continue
                neighbors[other]?.remove(b)
                val left = aNeighbors.remove(other)
                val right = bNeighbors[other]
                if (left == null || right == null) {
                    neighbors[other]?.remove(a)
                    continue
                }
                val merged = max(left, right)
                aNeighbors[other] = merged
                neighbors.getValue(other)[a] = merged
                queue += Edge(min(a, other), max(a, other), merged)
            }
        }
        return groups.values.map { it.toList() }
    }

    private fun calibrateSlow(routes: List<Route>, reps: List<Representative>, labels: IntArray,
                              fallback: Double): Map<Int, Double> {
        val regions = labels.filter { it >= 0 }.distinct().associateWith { label ->
            reps.indices.filter { labels[it] == label }
        }
        val grouped = mutableMapOf<Int, MutableList<Double>>()
        for (route in routes) {
            val start = route.samples.first().point
            val nearest = regions.entries.flatMap { (label, indices) -> indices.map { label to
                distance(start, reps[it].point) } }.minByOrNull { it.second }
            if (nearest != null && nearest.second <= WALK_MAX_EPS_M)
                grouped.getOrPut(nearest.first) { mutableListOf() } += routeExtent(route)
        }
        val regionCaps = regions.keys.associateWith { label ->
            grouped[label]?.takeIf { it.size >= 5 }?.maxOrNull()?.coerceAtLeast(DEDUP) ?: fallback
        }
        return regions.keys.associateWith { regionCaps[it] ?: fallback }
    }

    private fun cluster(members: List<Sample>, key: String,
                        cap: Double, regime: String, origin: LatLng,
                        dates: Map<String, String>): Cluster {
        val histories = members.map { it.history }.toSet()
        val point = mean(members.map { it.point })
        val radius = max(15.0, members.maxOf { distance(it.point, point) })
        val cells = members.mapTo(linkedSetOf()) {
            RouteAliasCellPlanner.cellFor(unproject(it.point, origin)).cellId
        }
        return Cluster(key, unproject(point, origin), histories,
            histories.mapNotNull(dates::get).toSet(), cap, regime,
            radius, cells)
    }
    private fun mean(points: List<OpticsXi.Point>) = OpticsXi.Point(
        points.map { it.x }.average(), points.map { it.y }.average())
    private fun diameter(samples: List<Sample>): Double = samples.indices.maxOfOrNull { a ->
        (a + 1 until samples.size).maxOfOrNull { b -> distance(samples[a].point, samples[b].point) } ?: 0.0
    } ?: 0.0
    private fun distance(a: OpticsXi.Point, b: OpticsXi.Point) = hypot(a.x - b.x, a.y - b.y)
    private fun project(point: LatLng, origin: LatLng) = OpticsXi.Point(
        EARTH * Math.toRadians(point.longitude - origin.longitude) * cos(Math.toRadians(origin.latitude)),
        EARTH * Math.toRadians(point.latitude - origin.latitude))
    private fun unproject(point: OpticsXi.Point, origin: LatLng) = LatLng(
        origin.latitude + Math.toDegrees(point.y / EARTH),
        origin.longitude + Math.toDegrees(point.x / (EARTH * cos(Math.toRadians(origin.latitude)))))
}
