package com.example.chatagent.platform.map.engine

import com.example.chatagent.designsystem.theme.MapVisualColors

import androidx.compose.ui.graphics.toArgb
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.backgroundOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.visibility

/**
 * 길 뷰(Route Only View) 전용 MapLibre 스타일.
 * 일반 도로, 건물 등 복잡한 도시 인공 요소를 숨기고,
 * 공통 건물 색상 배경에 실제로 이동하며 만든 길과 수면을 표시합니다.
 */
object MapLibreRoadOnlyStyle {
    private val background = MapVisualColors.BuildingDefault.toArgb()

    private val waterTokens = listOf("water", "river", "lake", "canal", "stream")

    fun apply(style: Style) {
        style.layers.forEach { layer ->
            val id = layer.id
            when {
                // 1. 영역 뷰의 공통 건물 색상과 같은 길 뷰 배경
                layer is BackgroundLayer -> {
                    layer.setProperties(
                        visibility(Property.VISIBLE),
                        backgroundColor(background),
                        backgroundOpacity(1f)
                    )
                }

                // 2. 바다와 호수는 물 색상으로 표시
                layer is FillLayer && containsToken(id, waterTokens) ->
                    layer.setProperties(
                        visibility(Property.VISIBLE),
                        fillColor(MapVisualColors.WaterArgb),
                        fillOpacity(1f)
                    )

                // 수계 라인, 일반 도로, 건물, 녹지와 라벨은 숨김
                else -> {
                    layer.setProperties(visibility(Property.NONE))
                }
            }
        }
    }

    private fun containsToken(id: String, tokens: List<String>): Boolean =
        tokens.any { id.contains(it, ignoreCase = true) }
}
