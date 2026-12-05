package com.example.chatagent.platform.map.route

import com.example.chatagent.platform.map.route.DensityRoadGeoJsonMapper
import com.example.chatagent.platform.map.route.DensityRoadSegment

import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.maps.model.LatLng
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * 나만의 길 뷰(Route Only View)에서 사용자의 실제 이동 경로(5단계 도로망) 및 실시간 산책로를
 * MapLibre의 FeatureCollection으로 변환하는 매퍼.
 */
object DensityRoadGeoJsonMapper {

    fun toGeoJson(
        segments: List<DensityRoadSegment>,
        realtimePoints: List<LatLng> = emptyList(),
        realtimeColor: Int = 0xFFFF8000.toInt()
    ): FeatureCollection {
        val features = ArrayList<Feature>(segments.size + (if (realtimePoints.size >= 2) 1 else 0))

        // 1. 과거 기록 기반 5단계 도로망 세그먼트
        segments.forEach { segment ->
            if (segment.points.size >= 2) {
                val displayPoints = RoutePathSmoother.smoothForDisplay(segment.points)
                val coordinates = displayPoints.map { Point.fromLngLat(it.longitude, it.latitude) }
                val lineString = LineString.fromLngLats(coordinates)
                val feature = Feature.fromGeometry(lineString).apply {
                    addStringProperty("recordId", segment.recordId)
                    addNumberProperty("level", segment.tier.level)
                    addNumberProperty("lineWidth", segment.tier.lineWidth)
                    addBooleanProperty("isSelected", segment.isSelected)
                    addBooleanProperty("isRealtime", false)
                    addStringProperty("color", colorToHex(segment.color.toArgb()))
                }
                features.add(feature)
            }
        }

        // 2. 실시간 산책 궤적 (산책 중일 때)
        if (realtimePoints.size >= 2) {
            val displayPoints = RoutePathSmoother.smoothForDisplay(realtimePoints)
            val coordinates = displayPoints.map { Point.fromLngLat(it.longitude, it.latitude) }
            val lineString = LineString.fromLngLats(coordinates)
            val feature = Feature.fromGeometry(lineString).apply {
                addStringProperty("recordId", "realtime_walk")
                addNumberProperty("level", 5)
                addNumberProperty("lineWidth", 22f)
                addBooleanProperty("isSelected", true)
                addBooleanProperty("isRealtime", true)
                addStringProperty("color", colorToHex(realtimeColor))
            }
            features.add(feature)
        }

        return FeatureCollection.fromFeatures(features)
    }

    private fun colorToHex(colorInt: Int): String {
        return String.format("#%06X", 0xFFFFFF and colorInt)
    }
}
