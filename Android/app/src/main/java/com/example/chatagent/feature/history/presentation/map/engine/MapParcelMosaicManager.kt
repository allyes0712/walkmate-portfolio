package com.example.chatagent.feature.history.presentation.map.engine

import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color as AndroidColor
import androidx.core.graphics.ColorUtils
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng

data class ParcelMosaicOverlayItem(
    val clusterId: String,
    val position: LatLng,
    val descriptor: BitmapDescriptor,
    val radiusMeters: Float = MapParcelMosaicManager.MOSAIC_RADIUS_METERS
)

/**
 * 지도 위 건물과 대지 구획을 모던한 건축 파셀(블록 조각) 형태로 색칠하고,
 * 여러 기록이 동일한 위치에 겹치면 블록을 잘게 쪼개어(Subdivide)
 * 각 기록의 색상들을 퍼즐 모자이크처럼 채워주는 매니저.
 */
object MapParcelMosaicManager {
    /**
     * 📍 퍼즐 모자이크 전체 반경 (미터 단위)
     * - 약 32m (직경 64m로 각 퍼즐 조각이 약 18m 크기의 건물 필지와 매칭)
     */
    const val MOSAIC_RADIUS_METERS = 32f
    private const val BITMAP_SIZE = 256

    // 리컴포지션 시 비트맵 재생성을 방지하는 캐시
    private val descriptorCache = mutableMapOf<String, BitmapDescriptor>()

    /**
     * 클러스터별로 사진 기록들의 색상 조각 오버레이를 생성합니다.
     * 사진(이미지 업로드)이 있는 기록만 조각으로 채워집니다.
     */
    fun generateParcelMosaics(
        context: Context,
        clusters: List<HistoryCluster>
    ): List<ParcelMosaicOverlayItem> {
        if (clusters.isEmpty()) return emptyList()

        try {
            com.google.android.gms.maps.MapsInitializer.initialize(context)
        } catch (_: Exception) {}

        val result = mutableListOf<ParcelMosaicOverlayItem>()

        for (cluster in clusters) {
            // [색 tint 조건]: 사진(이미지 업로드)이 있는 기록만 필터링!
            val photoRecords = cluster.records
                .filter { it.photoPath != null }
                .sortedBy { it.timestamp } // 시간순 정렬: 첫 사진부터 순서대로 조각 배치

            // 사진 기록이 없는 위치는 조각을 생성하지 않음
            if (photoRecords.isEmpty()) continue

            // 각 사진에서 추출된 액센트 색상 목록
            val pieceColors = photoRecords.map { getRecordColorInt(it) }

            val cacheKey = "${cluster.id}_${pieceColors.size}_${pieceColors.joinToString(",")}"
            val descriptor = descriptorCache[cacheKey] ?: run {
                createPuzzleMosaicDescriptor(pieceColors)?.also {
                    descriptorCache[cacheKey] = it
                }
            }

            if (descriptor != null) {
                result.add(
                    ParcelMosaicOverlayItem(
                        clusterId = cluster.id,
                        position = cluster.position,
                        descriptor = descriptor,
                        radiusMeters = MOSAIC_RADIUS_METERS
                    )
                )
            }
        }

        return result
    }

    /**
     * 사진 기록들의 색상을 바탕으로 퍼즐 조각들을 생성합니다.
     * - 1번째 사진: 정중앙 조각 1개만 색칠됨
     * - 2번째 사진: 바로 그 오른쪽 옆 조각이 채워짐
     * - 3번째 사진: 바로 그 아래 조각이 채워짐
     * - N번째 사진: 인접한 슬롯에 차례대로 조각이 하나씩 맞춰짐!
     */
    private fun createPuzzleMosaicDescriptor(pieceColors: List<Int>): BitmapDescriptor? {
        val bitmap = Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            color = AndroidColor.argb(240, 255, 255, 255) // 또렷한 퍼즐 테두리
        }
        val innerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = AndroidColor.argb(60, 255, 255, 255) // 부드러운 입체 하이라이트
        }

        val padding = 20f
        val gap = 6f
        val usableWidth = BITMAP_SIZE - padding * 2
        val cols = 3
        val rows = 3
        val cellW = (usableWidth - gap * (cols - 1)) / cols
        val cellH = (usableWidth - gap * (rows - 1)) / rows

        // 퍼즐이 채워지는 순서:
        // 1. 중앙 (1, 1) -> 첫 번째 사진
        // 2. 우측 (1, 2) -> 두 번째 사진 (그 옆)
        // 3. 하단 (2, 1) -> 세 번째 사진
        // 4. 우하단 (2, 2) -> 네 번째 사진
        // 5. 좌측 (1, 0)
        // 6. 상단 (0, 1)
        // 7. 좌하단 (2, 0)
        // 8. 우상단 (0, 2)
        // 9. 좌상단 (0, 0)
        val slotSequence = listOf(
            Pair(1, 1), // 1: 중앙 (기본 1개)
            Pair(1, 2), // 2: 바로 우측 옆
            Pair(2, 1), // 3: 바로 하단
            Pair(2, 2), // 4: 우측 하단
            Pair(1, 0), // 5: 바로 좌측
            Pair(0, 1), // 6: 바로 상단
            Pair(2, 0), // 7: 좌측 하단
            Pair(0, 2), // 8: 우측 상단
            Pair(0, 0)  // 9: 좌측 상단
        )

        // 사진 기록 수만큼 슬롯에 순서대로 조각 채우기
        val countToDraw = pieceColors.size.coerceAtMost(slotSequence.size)

        for (i in 0 until countToDraw) {
            val (r, c) = slotSequence[i]
            val color = pieceColors[i]

            val left = padding + c * (cellW + gap)
            val top = padding + r * (cellH + gap)
            val right = left + cellW
            val bottom = top + cellH
            val rect = RectF(left, top, right, bottom)

            // 조각 본체 채우기 (맑고 선명한 반투명 톤)
            fillPaint.color = ColorUtils.setAlphaComponent(color, 215)
            canvas.drawRoundRect(rect, 7f, 7f, fillPaint)

            // 퍼즐 조각 외곽선 (선명한 화이트)
            canvas.drawRoundRect(rect, 7f, 7f, strokePaint)

            // 내부 은은한 하이라이트
            val innerRect = RectF(left + 2f, top + 2f, right - 2f, bottom - 2f)
            canvas.drawRoundRect(innerRect, 5f, 5f, innerHighlightPaint)
        }

        return try {
            BitmapDescriptorFactory.fromBitmap(bitmap)
        } catch (e: Exception) {
            null
        }
    }

    private fun getRecordColorInt(record: HistoryItem): Int {
        record.accentColorHex?.let { hex ->
            try {
                val cleanHex = if (hex.startsWith("#")) hex else "#$hex"
                return AndroidColor.parseColor(cleanHex)
            } catch (_: Exception) {}
        }
        return when {
            record.isMediaPlaying -> 0xFF5F7D65.toInt() // Success
            record.mediaTitle.isNotBlank() && record.mediaTitle != "재생 중인 미디어 없음" -> 0xFF647766.toInt() // Primary
            record.photoPath != null -> 0xFF9A7848.toInt() // Warning
            else -> 0xFFA85D59.toInt() // Error
        }
    }
}
