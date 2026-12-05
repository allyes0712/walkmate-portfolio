package com.example.chatagent.feature.history.presentation.map.util

import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.route.RouteOverlapAnalyzer
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.util.computeCameraCenterAboveHistoryCard
import com.example.chatagent.feature.history.presentation.map.util.distanceBetweenHistoryClusters
import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime
import com.example.chatagent.feature.history.presentation.map.util.formatHistoryDistance
import com.example.chatagent.feature.history.presentation.map.util.groupRecordsIntoClusters
import com.example.chatagent.feature.history.presentation.map.util.resolveMarkerColors

import androidx.compose.foundation.layout.*
import kotlin.math.pow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 마커가 화면 하단의 히스토리 카드(약 300dp) 바로 위,
 * 남은 화면 영역의 정중앙에 위치하도록 카메라 중심 LatLng 좌표를 계산합니다.
 */
fun computeCameraCenterAboveHistoryCard(
    markerPosition: LatLng,
    zoom: Float,
    bearingDegrees: Float = 0f,
    isMapLibre: Boolean = false,
    cardHeightDp: Float = 300f
): LatLng {
    val offsetYDp = cardHeightDp / 2f // 약 150dp
    val latRad = Math.toRadians(markerPosition.latitude)
    val cosLat = kotlin.math.cos(latRad)
    // Web Mercator scale: GoogleMap(256px 타일) vs MapLibre(512px 타일)
    val effectiveZoom = if (isMapLibre) zoom.toDouble() + 1.0 else zoom.toDouble()
    val latOffsetDegrees = (offsetYDp * 1.40625 * cosLat) / Math.pow(2.0, effectiveZoom)

    val bearingRad = Math.toRadians(bearingDegrees.toDouble())
    val dLat = -latOffsetDegrees * kotlin.math.cos(bearingRad)
    val dLng = if (cosLat > 0.001) {
        -latOffsetDegrees / cosLat * kotlin.math.sin(bearingRad)
    } else 0.0

    return LatLng(
        markerPosition.latitude + dLat,
        markerPosition.longitude + dLng
    )
}

internal fun distanceBetweenHistoryClusters(
    first: HistoryCluster,
    second: HistoryCluster
): Double = LocationCaptureHelper.computeDistanceMeters(
    first.position.latitude,
    first.position.longitude,
    second.position.latitude,
    second.position.longitude
)

internal fun formatHistoryDistance(distanceMeters: Double): String =
    String.format(Locale.KOREA, "%.2fkm", distanceMeters / 1000.0)

internal fun resolveHistoryRecordPosition(record: HistoryItem): LatLng? {
    val storedPosition = if (
        record.latitude?.isFinite() == true &&
        record.longitude?.isFinite() == true &&
        record.latitude in -90.0..90.0 &&
        record.longitude in -180.0..180.0
    ) {
        LatLng(record.latitude, record.longitude)
    } else {
        null
    }
    val validRoute = record.routePoints.filter {
        it.latitude.isFinite() && it.longitude.isFinite() &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0
    }
    val routeMidpoint = LocationCaptureHelper.calculateRouteMidpoint(validRoute)

    if (storedPosition == null) return routeMidpoint
    if (record.photoPath != null || validRoute.size < 2 || routeMidpoint == null) {
        return storedPosition
    }

    val distanceFromRoute = LocationCaptureHelper.computeDistanceMeters(
        storedPosition.latitude,
        storedPosition.longitude,
        routeMidpoint.latitude,
        routeMidpoint.longitude
    )
    return if (distanceFromRoute > 3.0) routeMidpoint else storedPosition
}

internal fun groupRecordsIntoClusters(records: List<HistoryItem>): List<HistoryCluster> {
    val positionedRecords = records.mapNotNull { record ->
        resolveHistoryRecordPosition(record)?.let { record to it }
    }
    val clusters = mutableListOf<HistoryCluster>()

    for ((record, position) in positionedRecords) {
        val lat = position.latitude
        val lng = position.longitude

        // 35m 이내에 위치한 기존 클러스터 탐색
        val matchIndex = clusters.indexOfFirst { cluster ->
            val dist = FloatArray(1)
            android.location.Location.distanceBetween(
                cluster.position.latitude, cluster.position.longitude,
                lat, lng, dist
            )
            dist[0] < 35f
        }

        if (matchIndex >= 0) {
            val existing = clusters[matchIndex]
            clusters[matchIndex] = existing.copy(records = existing.records + record)
        } else {
            clusters.add(
                HistoryCluster(
                    id = record.id,
                    position = LatLng(lat, lng),
                    address = record.locationAddress,
                    records = listOf(record)
                )
            )
        }
    }
    return clusters
}

/** Groups walk markers only when their complete routes overlap bidirectionally. */
internal fun mapHistoryPointsByRouteOverlap(
    records: List<HistoryItem>,
    defaultThemeColor: Color
): List<MapLibreHistoryPoint> {
    val recordsById = records.associateBy { it.id }
    val routeGroups = RouteOverlapAnalyzer.groupRecordIds(records)
    val groupedRouteIds = routeGroups.flatten().toSet()
    val groups = routeGroups + records
        .asSequence()
        .filterNot { it.id in groupedRouteIds }
        .map { setOf(it.id) }
        .toList()

    return groups.mapNotNull { recordIds ->
        val recordsInGroup = recordIds.mapNotNull(recordsById::get)
            .sortedWith(compareBy<HistoryItem> { it.timestamp }.thenBy { it.id })
        val representative = recordsInGroup.firstOrNull() ?: return@mapNotNull null
        val position = resolveHistoryRecordPosition(representative) ?: return@mapNotNull null
        val colors = resolveMarkerColors(recordsInGroup, defaultThemeColor).map { it.toArgb() }
        MapLibreHistoryPoint(
            id = representative.id,
            position = position,
            color = colors.firstOrNull() ?: defaultThemeColor.toArgb(),
            colors = colors,
            count = recordsInGroup.size,
            hasPhotoColor = recordsInGroup.any { it.accentColorHex != null },
            selectionId = representative.id,
            selectionIds = recordIds
        )
    }
}

/**
 * Expands the route-overlap markers back to one 3D anchor per History record.
 *
 * MapLibre deliberately aggregates overlapping walks so the 2D map remains
 * readable. The Filament garden has a different contract: every stored record
 * must own an object. Feeding the aggregated marker list directly to Filament
 * silently dropped every record after the representative one.
 */
internal fun mapHistoryPlantPointsPerRecord(
    records: List<HistoryItem>,
    routeMarkers: List<MapLibreHistoryPoint>,
    defaultThemeColor: Color
): List<MapLibreHistoryPoint> {
    val recordsById = records.associateBy { it.id }

    return routeMarkers.flatMap { marker ->
        marker.selectionIds
            .mapNotNull(recordsById::get)
            .sortedWith(compareBy<HistoryItem> { it.timestamp }.thenBy { it.id })
            .mapNotNull { record ->
                val position = resolveHistoryRecordPosition(record) ?: return@mapNotNull null
                val color = resolveMarkerColors(listOf(record), defaultThemeColor)
                    .firstOrNull()
                    ?.toArgb()
                    ?: defaultThemeColor.toArgb()

                marker.copy(
                    id = record.id,
                    position = position,
                    color = color,
                    colors = listOf(color),
                    hasPhotoColor = record.accentColorHex != null,
                    selectionId = record.id
                )
            }
    }
}

/**
 * 각 HistoryItem의 고유 테마 색상을 추출합니다.
 * 사진 등에서 추출된 accentColorHex(색상 테마)가 있으면 해당 색상을 우선 사용하고,
 * 색상 테마가 없는 포인트는 앱의 테마 컬러(defaultThemeColor)로 일치시킵니다.
 */
internal fun formatClusterDateTime(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy.MM.dd a h:mm", Locale.KOREA)
    return sdf.format(Date(timestamp))
}

/**
 * 지리적으로 인접한 기록들을 하나의 위치 클러스터로 묶는 데이터 모델
 */
