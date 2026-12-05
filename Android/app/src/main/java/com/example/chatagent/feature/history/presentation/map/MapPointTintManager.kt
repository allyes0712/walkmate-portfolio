package com.example.chatagent.feature.history.presentation.map

import com.example.chatagent.feature.history.presentation.map.MapPointTintManager
import com.example.chatagent.feature.history.presentation.map.NeighborOffset
import com.example.chatagent.feature.history.presentation.map.TintOverlayItem

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.core.graphics.ColorUtils
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow

data class TintOverlayItem(
    val id: String,
    val position: LatLng,
    val descriptor: BitmapDescriptor,
    val radiusMeters: Float = MapPointTintManager.TINT_RADIUS_METERS
)

private data class NeighborOffset(
    val id: String,
    val dxMeters: Double,
    val dyMeters: Double
)

/**
 * 지도 위 특정 기록 포인트 주변을 부드러운 수채화 감성으로 물들이는 오버레이 매니저.
 *
 * - 전체 지도가 아닌, 각 사진 기록 포인트의 반경(기본 250m) 영역만 감성 톤으로 물들입니다.
 * - 이미 기록된 위치가 존재할 경우, 그 영역의 색상을 덮어쓰지 않고 자연스럽게 회피하며
 *   경계선이 부드러운 그라데이션으로 유기적으로 연결됩니다.
 * - 지도의 깨끗한 순백색 도로는 반투명 오버레이를 통해 선명하게 투과됩니다.
 */
object MapPointTintManager {
    /**
     * 📍 수채화 번짐 반경 (미터 단위)
     * - 기본값: 60f (골목 및 주변 블록 단위로 알맞은 크기)
     * - 원하는 반경(m)으로 직접 조절할 수 있습니다. (예: 50f ~ 80f)
     */
    const val TINT_RADIUS_METERS = 60f
    const val TINT_DIAMETER_METERS = TINT_RADIUS_METERS * 2f
    private const val BITMAP_SIZE = 160

    /**
     * 📍 오버레이 최대 투명도 (0~255)
     * - 도로의 깨끗한 흰색 대비를 유지하고 은은한 파스텔 번짐 느낌을 주도록 38(~15%)로 조정
     */
    private const val MAX_ALPHA = 38

    // Recomposition 시 비트맵 재생성을 방지하기 위한 캐시
    private val descriptorCache = mutableMapOf<String, BitmapDescriptor>()

    /**
     * History 기록들을 바탕으로 각 사진 기록 위치 주변 반경(250m)에 적용될
     * 수채화 물들이기 오버레이들을 계산합니다.
     *
     * 시간순(timestamp)으로 먼저 기록된 영역이 있을 경우,
     * 이후 기록은 이미 색칠된 영역을 자연스럽게 피하여(attenuation) 부드러운 그라데이션으로 번져나갑니다.
     */
    fun generateTintOverlays(context: Context, records: List<HistoryItem>): List<TintOverlayItem> {
        val validRecords = records.filter {
            it.latitude != null && it.longitude != null && (it.photoPath != null || it.accentColorHex != null)
        }
        if (validRecords.isEmpty()) return emptyList()

        try {
            com.google.android.gms.maps.MapsInitializer.initialize(context)
        } catch (_: Exception) {}

        // 1. 근접한(35m 이내) 기록들을 클러스터링하여 각 위치별 대표 포인트 산출
        data class ClusteredPoint(
            val id: String,
            val position: LatLng,
            val color: Int,
            val timestamp: Long
        )

        val clusters = mutableListOf<ClusteredPoint>()
        // 시간순(오래된 기록부터) 정렬하여 먼저 생성된 기록이 우선적으로 색상을 점유하도록 함
        val sortedRecords = validRecords.sortedBy { it.timestamp }

        for (record in sortedRecords) {
            val lat = record.latitude!!
            val lng = record.longitude!!
            val pos = LatLng(lat, lng)

            val matchIndex = clusters.indexOfFirst { c ->
                val dist = FloatArray(1)
                android.location.Location.distanceBetween(
                    c.position.latitude, c.position.longitude,
                    lat, lng, dist
                )
                dist[0] < 35f
            }

            val colorInt = getWatercolorColor(record.accentColorHex)
            if (matchIndex >= 0) {
                // 이미 해당 위치에 클러스터가 있다면 최신 사진 색상으로 갱신
                clusters[matchIndex] = clusters[matchIndex].copy(
                    color = colorInt,
                    timestamp = record.timestamp
                )
            } else {
                clusters.add(
                    ClusteredPoint(
                        id = record.id,
                        position = pos,
                        color = colorInt,
                        timestamp = record.timestamp
                    )
                )
            }
        }

        // 2. 각 포인트별로 이전 포인트들과의 중첩을 회피하는 그라데이션 비트맵 생성
        val overlays = mutableListOf<TintOverlayItem>()

        for (k in clusters.indices) {
            val current = clusters[k]

            // 반경 2배(500m) 이내에 존재하는 이전 포인트들(j < k) 탐색
            val priorNeighbors = mutableListOf<NeighborOffset>()
            for (j in 0 until k) {
                val prior = clusters[j]
                val latDiffMeters = (prior.position.latitude - current.position.latitude) * 110574.0
                val lngDiffMeters = (prior.position.longitude - current.position.longitude) * 111320.0 *
                        cos(Math.toRadians(current.position.latitude))
                val centerDist = hypot(lngDiffMeters, latDiffMeters)
                if (centerDist < TINT_RADIUS_METERS * 2.0) {
                    priorNeighbors.add(NeighborOffset(prior.id, lngDiffMeters, latDiffMeters))
                }
            }

            // 캐시 키: 본인 ID + 색상 + 반경 + 투명도 + 인접 이전 이웃 목록
            val neighborHash = priorNeighbors.joinToString(",") { "${it.id}:${(it.dxMeters).toInt()}_${(it.dyMeters).toInt()}" }
            val cacheKey = "${current.id}_${current.color}_${current.timestamp}_${TINT_RADIUS_METERS}_${MAX_ALPHA}_$neighborHash"

            val descriptor = descriptorCache[cacheKey] ?: run {
                createWatercolorBitmapDescriptor(current.color, priorNeighbors)?.also {
                    descriptorCache[cacheKey] = it
                }
            }

            if (descriptor != null) {
                overlays.add(
                    TintOverlayItem(
                        id = current.id,
                        position = current.position,
                        descriptor = descriptor,
                        radiusMeters = TINT_RADIUS_METERS
                    )
                )
            }
        }

        return overlays
    }

    /**
     * 특정 포인트의 수채화 번짐 비트맵 생성:
     * - 중심으로부터의 거리에 따른 부드러운 코사인 제곱(cosine-squared) 감쇄
     * - 이미 존재하는 이전 포인트 영역에 닿을 경우, 그 영역의 점유율에 비례하여 자연스럽게 회피
     */
    private fun createWatercolorBitmapDescriptor(
        color: Int,
        priorNeighbors: List<NeighborOffset>
    ): BitmapDescriptor? {
        val bitmap = Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(BITMAP_SIZE * BITMAP_SIZE)
        val cx = BITMAP_SIZE / 2f
        val cy = BITMAP_SIZE / 2f
        val metersPerPixel = TINT_DIAMETER_METERS / BITMAP_SIZE

        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF

        for (y in 0 until BITMAP_SIZE) {
            val dy = (y - cy) * metersPerPixel
            val yIdx = y * BITMAP_SIZE
            for (x in 0 until BITMAP_SIZE) {
                val dx = (x - cx) * metersPerPixel
                val distToCenter = hypot(dx, dy).toFloat()
                if (distToCenter >= TINT_RADIUS_METERS) {
                    pixels[yIdx + x] = 0
                    continue
                }

                val t = distToCenter / TINT_RADIUS_METERS
                // 부드러운 수채화 감쇄 곡선 (끝부분 미분계수가 0으로 완벽히 투명화)
                val baseFalloff = cos(t * (Math.PI / 2.0)).pow(2.0).toFloat()

                // 기존 기록이 있는 영역은 자연스럽게 회피하여 그라데이션 처리
                var availableFactor = 1.0f
                for (neighbor in priorNeighbors) {
                    val distToNeighbor = hypot(dx - neighbor.dxMeters, dy - neighbor.dyMeters).toFloat()
                    if (distToNeighbor < TINT_RADIUS_METERS) {
                        val tn = distToNeighbor / TINT_RADIUS_METERS
                        val neighborIntensity = cos(tn * (Math.PI / 2.0)).pow(2.0).toFloat()
                        availableFactor *= (1.0f - neighborIntensity)
                    }
                }

                val alpha = (baseFalloff * availableFactor * MAX_ALPHA).toInt().coerceIn(0, 255)
                if (alpha <= 0) {
                    pixels[yIdx + x] = 0
                } else {
                    pixels[yIdx + x] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
        }

        bitmap.setPixels(pixels, 0, BITMAP_SIZE, 0, 0, BITMAP_SIZE, BITMAP_SIZE)
        return try {
            BitmapDescriptorFactory.fromBitmap(bitmap)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 사진에서 추출된 액센트 색상을 맑고 산뜻한 수채화 톤(적정 채도/명도)으로 보정
     */
    fun getWatercolorColor(colorHex: String?): Int {
        val base = colorHex?.let {
            try {
                AndroidColor.parseColor(if (it.startsWith("#")) it else "#$it")
            } catch (_: Exception) {
                null
            }
        } ?: 0xFF4CAF50.toInt()

        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(base, hsl)
        // 사진 고유의 색조(Hue)는 그대로 유지
        // 채도는 50% ~ 75%로 조절하여 맑은 수채화 물감 느낌 부여
        hsl[1] = hsl[1].coerceIn(0.75f, 1.00f)
        // 명도는 52% ~ 65%로 맞추어 너무 칙칙하거나 날아가지 않도록 보정
        hsl[2] = hsl[2].coerceIn(0.52f, 0.65f)

        return ColorUtils.HSLToColor(hsl)
    }
}
