package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.feature.history.data.RouteSpeedRegimes
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.coordinates
import com.example.chatagent.platform.map.route.RouteOverlapAnalyzer
import com.google.android.gms.maps.model.LatLng

/** 비교할 원본 기록과 관측 구간을 함께 보관해 지도와 거리·시간이 같은 구간을 가리키게 한다. */
internal class WalkingCourse(
    val historyId: String,
    val startMillis: Long,
    val endMillis: Long,
    val points: List<LatLng>,
    val lengthMeters: Double
) {
    val durationMillis get() = endMillis - startMillis

    companion object {
        const val MIN_LENGTH_METERS = 200

        fun from(record: HistoryItem): List<WalkingCourse> {
            val points = record.routePoints
            val timings = record.routePointTimings
            if (!record.isWalkRecord || points.size < 2 || timings.size != points.size) return emptyList()
            // 관측 시각이 누락되거나 순서가 뒤집힌 기록에 전체 산책 시간으로 구간 시간을 추정하지 않는다.
            val times = LongArray(points.size) { i -> timings[i]?.recordedAtEpochMs ?: return emptyList() }
            if (points.any { !it.latitude.isFinite() || !it.longitude.isFinite() } ||
                (1 until times.size).any { times[it] <= times[it - 1] }
            ) return emptyList()

            return buildList {
                var start = 0
                for (end in 1..points.size) {
                    // moving_analysis처럼 45초 초과 공백을 속도 분류 전에 끊는다. 경계 양끝은 서로 다른 구간이다.
                    if (end < points.size && times[end] - times[end - 1] <= RouteSpeedRegimes.SPARSE_GAP_MS) continue
                    if (end - start >= 2) {
                        val chunk = record.copy(routePoints = points.subList(start, end),
                            routePointTimings = timings.subList(start, end), subRoutes = emptyList())
                        addAll(walkingSections(chunk))
                    }
                    start = end
                }
            }
        }

        private fun walkingSections(chunk: HistoryItem): List<WalkingCourse> =
            RouteSpeedRegimes.classify(chunk).orEmpty().filter { it.speedRegime == "slow" }.mapNotNull { section ->
                val path = section.coordinates(chunk.routePoints)
                val length = path.zipWithNext(RouteOverlapAnalyzer::distanceMeters).sum()
                if (length < MIN_LENGTH_METERS) null
                else WalkingCourse(chunk.id, section.startEpochMs, section.endEpochMs, path, length)
            }
    }
}
