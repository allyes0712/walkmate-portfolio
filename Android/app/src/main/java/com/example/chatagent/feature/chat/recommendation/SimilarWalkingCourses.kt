package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.platform.map.route.RouteOverlapAnalyzer
import com.example.chatagent.platform.map.route.RouteOverlapAnalyzer.distanceMeters
import com.example.chatagent.platform.map.route.RouteOverlapAnalyzer.interpolate
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs
import kotlin.math.ceil

internal enum class CourseLength { LONGER, SHORTER }

internal data class CourseComparison(
    val base: WalkingCourse,
    val alternative: WalkingCourse,
    val startDistanceMeters: Double,
    val alternativeOverlap: Double,
    val score: Double,
    val differentParts: List<List<LatLng>> = emptyList()
) {
    val extraMeters get() = alternative.lengthMeters - base.lengthMeters
    val extraMillis get() = alternative.durationMillis - base.durationMillis
}

internal object SimilarWalkingCourses {
    // moving_analysis의 기준 그룹 추천 정책. 이용 빈도는 경로 모양의 유사도를 나타내지 않는다.
    private const val SAMPLE_METERS = 20.0
    private const val OVERLAP_RADIUS_METERS = 40.0
    private const val MAX_START_METERS = 1_000.0
    private const val MIN_OVERLAP = 0.20
    private const val MAX_LENGTH_RATIO = 2.0
    private const val OVERLAP_WEIGHT = 0.55
    private const val LENGTH_WEIGHT = 0.20
    private const val TIME_WEIGHT = 0.15
    private const val START_WEIGHT = 0.10
    private const val SAME_OVERLAP = 0.75
    private const val SAME_ENDPOINT_METERS = 150.0
    private const val SAME_LENGTH_RATIO = 1.3
    private const val SAME_PROGRESS_METERS = 100.0
    private const val PROGRESS_INTERVALS = 50

    private class Sampled(val course: WalkingCourse) {
        val points = RouteOverlapAnalyzer.sampleRoute(course.points, SAMPLE_METERS)
        val index = RouteOverlapAnalyzer.SegmentIndex(points, OVERLAP_RADIUS_METERS, SAMPLE_METERS)
        val progress by lazy {
            RouteOverlapAnalyzer.sampleRoute(course.points, course.lengthMeters / PROGRESS_INTERVALS)
        }

        fun overlapWith(other: Sampled) = points.count(other.index::isNearSample).toDouble() / points.size
    }

    /** 기준 구간과만 비교해 사용자가 연 카드에 필요한 길고 짧은 대안을 하나씩 구한다. */
    suspend fun compare(base: WalkingCourse, courses: List<WalkingCourse>): Map<CourseLength, CourseComparison> {
        val reference = Sampled(base)
        val best = mutableMapOf<CourseLength, CourseComparison>()
        for (course in courses) {
            currentCoroutineContext().ensureActive()
            val match = match(reference, course) ?: continue
            val direction = if (match.extraMeters > 0) CourseLength.LONGER else CourseLength.SHORTER
            val previous = best[direction]
            if (previous == null || order.compare(match, previous) < 0) best[direction] = match
        }
        if (best.isEmpty()) return emptyMap()
        // 지도에서는 기준 길의 실제 굽은 부분까지 보존한다. 20m 등간격 랭킹 표본은 모서리를 건너뛸 수 있다.
        val referenceLine = RouteOverlapAnalyzer.SegmentIndex(subdivide(base.points), OVERLAP_RADIUS_METERS, SAMPLE_METERS)
        return best.mapValues { (_, match) -> match.copy(differentParts = differentParts(referenceLine, match.alternative)) }
    }

    private val order = compareByDescending<CourseComparison> { it.score }
        .thenBy { it.startDistanceMeters }.thenBy { it.alternative.historyId }.thenBy { it.alternative.startMillis }

    private fun match(reference: Sampled, candidate: WalkingCourse): CourseComparison? {
        val base = reference.course
        val lengthFit = minOf(base.lengthMeters, candidate.lengthMeters) / maxOf(base.lengthMeters, candidate.lengthMeters)
        // 표본 간격보다 작은 거리 차이는 '더 길게/짧게'의 근거로 사용하지 않는다.
        if (lengthFit < 1 / MAX_LENGTH_RATIO || abs(candidate.lengthMeters - base.lengthMeters) < SAMPLE_METERS) return null
        val start = distanceMeters(base.points.first(), candidate.points.first())
        if (start > MAX_START_METERS) return null
        val sampled = Sampled(candidate)
        val candidateOverlap = sampled.overlapWith(reference)
        if (candidateOverlap < MIN_OVERLAP) return null
        val overlap = minOf(candidateOverlap, reference.overlapWith(sampled))
        if (overlap < MIN_OVERLAP || overlap == 1.0) return null
        // 같은 방향·길이·진행 모양의 반복 기록을 대안으로 되돌려 주지 않는다.
        if (overlap >= SAME_OVERLAP && lengthFit >= 1 / SAME_LENGTH_RATIO && start <= SAME_ENDPOINT_METERS &&
            distanceMeters(base.points.last(), candidate.points.last()) <= SAME_ENDPOINT_METERS &&
            reference.progress.zip(sampled.progress, ::distanceMeters).average() <= SAME_PROGRESS_METERS
        ) return null
        val timeFit = minOf(base.durationMillis, candidate.durationMillis).toDouble() / maxOf(base.durationMillis, candidate.durationMillis)
        val score = OVERLAP_WEIGHT * overlap + LENGTH_WEIGHT * lengthFit +
            TIME_WEIGHT * timeFit + START_WEIGHT * (1 - start / MAX_START_METERS)
        return CourseComparison(base, candidate, start, candidateOverlap, score)
    }

    private fun subdivide(points: List<LatLng>): List<LatLng> = buildList {
        add(points.first())
        for (i in 1 until points.size) {
            val start = points[i - 1]
            val end = points[i]
            val count = ceil(distanceMeters(start, end) / SAMPLE_METERS).toInt()
            for (part in 1 until count) add(interpolate(start, end, part.toDouble() / count))
            if (count > 0) add(end)
        }
    }

    private fun differentParts(reference: RouteOverlapAnalyzer.SegmentIndex, candidate: WalkingCourse): List<List<LatLng>> {
        val parts = mutableListOf<List<LatLng>>()
        var current = mutableListOf<LatLng>()
        // 실제 후보 선을 20m 이하로 잘라 중점이 기준 경로 밖인 조각만 연속된 색상선으로 묶는다.
        val points = subdivide(candidate.points)
        for (i in 1 until points.size) {
            val start = points[i - 1]
            val end = points[i]
            if (!reference.isWithinRoute(interpolate(start, end, 0.5))) {
                if (current.isEmpty()) current += start
                current += end
            } else if (current.isNotEmpty()) {
                parts += current
                current = mutableListOf()
            }
        }
        if (current.isNotEmpty()) parts += current
        return parts
    }
}
