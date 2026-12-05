package com.example.chatagent.feature.history.presentation.map.util

import com.example.chatagent.feature.history.presentation.map.util.getPrimaryClusterColor
import com.example.chatagent.feature.history.presentation.map.util.getRecordColor
import com.example.chatagent.feature.history.presentation.map.util.resolveMarkerColors

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.designsystem.theme.UiCommonColors
import com.google.android.gms.maps.model.LatLng

/**
 * 마커가 화면 하단의 히스토리 카드(약 300dp) 바로 위,
 * 남은 화면 영역의 정중앙에 위치하도록 카메라 중심 LatLng 좌표를 계산합니다.
 */
fun getRecordColor(record: HistoryItem, defaultThemeColor: Color = UiCommonColors.DefaultHistoryPoint): Color {
    record.accentColorHex?.let { hex ->
        try {
            val clean = hex.removePrefix("#").trim()
            val parsedLong = when (clean.length) {
                6 -> 0xFF000000 or clean.toLong(16)
                8 -> clean.toLong(16)
                else -> null
            }
            if (parsedLong != null) {
                return Color(parsedLong.toInt())
            }
            val cleanHex = if (hex.startsWith("#")) hex else "#$hex"
            return Color(android.graphics.Color.parseColor(cleanHex))
        } catch (_: Exception) {}
    }
    return defaultThemeColor
}

fun getPrimaryClusterColor(
    records: List<HistoryItem>,
    defaultThemeColor: Color
): Color {
    return records.firstOrNull()
        ?.let { getRecordColor(it, defaultThemeColor) }
        ?: defaultThemeColor
}

/**
 * 클러스터에 적용할 그라데이션 색상 목록을 계산한다.
 *
 * - 서로 다른 색상이 2개 이상이면 실제 기록 색상 목록 사용
 * - 복수 기록인데 색상이 모두 같으면 밝은 톤 -> 원래 톤 그라데이션
 * - 단일 기록이면 동일 색상 2개를 반환
 */
fun resolveMarkerColors(
    records: List<HistoryItem>,
    defaultThemeColor: Color
): List<Color> {
    val recordColors =
        records.map {
            getRecordColor(
                it,
                defaultThemeColor
            )
        }

    val distinctColors = recordColors.distinct()

    val primaryColor =
        distinctColors.firstOrNull()
            ?: defaultThemeColor

    return when {
        distinctColors.size >= 2 -> {
            distinctColors
        }

        records.size > 1 -> {
            listOf(
                Color(
                    red =
                        primaryColor.red +
                            (1f - primaryColor.red) * 0.32f,
                    green =
                        primaryColor.green +
                            (1f - primaryColor.green) * 0.32f,
                    blue =
                        primaryColor.blue +
                            (1f - primaryColor.blue) * 0.32f,
                    alpha = 1f
                ),
                primaryColor
            )
        }

        else -> {
            listOf(
                primaryColor,
                primaryColor
            )
        }
    }
}
