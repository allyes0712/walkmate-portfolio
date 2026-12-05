package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Color
import com.example.chatagent.platform.map.engine.MapLibreMinimalStyle
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth

internal fun updateRoadRouteLayers(style: Style, showRoads: Boolean) {
    updateBaseRoadLayers(style, showRoads)
    installHighlightedRoadLayers(style)
    installSelectedRoadRouteLayers(style)
    installRealtimeRoadLayers(style)
}

private fun updateBaseRoadLayers(style: Style, showRoads: Boolean) {
    val notSelectedFilter = Expression.eq(Expression.get("isSelected"), Expression.literal(false))
    // 4. 일반 기본 도로망 (showRoads = true일 때 내가 걸어서 만든 길망 렌더링)
    if (showRoads) {
        // 4-1. 영역 뷰와 같은 기본 도로 외곽선
        if (style.getLayer(ROAD_CASING_LAYER_ID) == null) {
            style.addBelowRoadMarkers(
                LineLayer(ROAD_CASING_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                    .withFilter(notSelectedFilter)
                    .withProperties(
                        lineColor(MapLibreMinimalStyle.roadCasing),
                        lineWidth(roadCasingWidthExpression(isHighlight = false)),
                        lineCap("round"),
                        lineJoin("round")
                    )
            )
        }

        // 4-2. 기본 도로 화이트 채움 (#FFFFFF)
        if (style.getLayer(ROAD_FILL_LAYER_ID) == null) {
            style.addLayerAbove(
                LineLayer(ROAD_FILL_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                    .withFilter(notSelectedFilter)
                    .withProperties(
                        lineColor(MapLibreMinimalStyle.roadFill),
                        lineWidth(roadFillWidthExpression(isHighlight = false)),
                        lineCap("round"),
                        lineJoin("round")
                    ),
                ROAD_CASING_LAYER_ID
            )
        }
    } else {
        style.getLayer(ROAD_CASING_LAYER_ID)?.let(style::removeLayer)
        style.getLayer(ROAD_FILL_LAYER_ID)?.let(style::removeLayer)
    }

}

private fun installHighlightedRoadLayers(style: Style) {
    val selectedFilter = Expression.all(
        Expression.eq(Expression.get("isSelected"), Expression.literal(true)),
        Expression.eq(Expression.get("isRealtime"), Expression.literal(false))
    )
    // 5. 내가 만든/선택된 경로 (showRoads와 무관하게 항상 활성화!)
    // 5-1. 세그먼트 하이라이트 그림자 (슬림하고 자연스러운 연석)
    if (style.getLayer(ROAD_HIGHLIGHT_SHADOW_LAYER_ID) == null) {
        style.addBelowRoadMarkers(
            LineLayer(ROAD_HIGHLIGHT_SHADOW_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                .withFilter(selectedFilter)
                .withProperties(
                    lineColor(Color.argb(80, 45, 35, 25)),
                    lineWidth(roadCasingWidthExpression(isHighlight = false)),
                    lineCap("round"),
                    lineJoin("round")
                )
        )
    }

    // 5-2. 세그먼트 하이라이트 테마 선 (기본 보도 폭과 동일하게 슬림 매칭)
    if (style.getLayer(ROAD_HIGHLIGHT_LINE_LAYER_ID) == null) {
        style.addLayerAbove(
            LineLayer(ROAD_HIGHLIGHT_LINE_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                .withFilter(selectedFilter)
                .withProperties(
                    lineColor(Expression.toColor(Expression.get("color"))),
                    lineOpacity(1.0f),
                    lineWidth(roadFillWidthExpression(isHighlight = false)),
                    lineCap("round"),
                    lineJoin("round")
                ),
            ROAD_HIGHLIGHT_SHADOW_LAYER_ID
        )
    }

}

private fun installSelectedRoadRouteLayers(style: Style) {
    // 5-3. 선택된 전체 원본 경로 (SelectedHistoryRoutes: 영역 뷰와 100% 동일한 선명하고 또렷한 두께)
    val routeFilter = Expression.eq(Expression.get("kind"), Expression.literal("route"))
    if (style.getLayer(ROAD_SELECTED_ROUTE_SHADOW_LAYER_ID) == null) {
        style.addBelowRoadMarkers(
            LineLayer(ROAD_SELECTED_ROUTE_SHADOW_LAYER_ID, ROAD_SELECTED_ROUTES_SOURCE_ID)
                .withFilter(routeFilter)
                .withProperties(
                    lineColor(Color.argb(80, 0, 0, 0)),
                    lineWidth(Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(13.5, 8f),
                        Expression.stop(18.5, 15f)
                    )),
                    lineCap("round"),
                    lineJoin("round")
                )
        )
    }
    if (style.getLayer(ROAD_SELECTED_ROUTE_LINE_LAYER_ID) == null) {
        style.addLayerAbove(
            LineLayer(ROAD_SELECTED_ROUTE_LINE_LAYER_ID, ROAD_SELECTED_ROUTES_SOURCE_ID)
                .withFilter(routeFilter)
                .withProperties(
                    lineColor(Expression.toColor(Expression.get("routeColor"))),
                    lineWidth(Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(13.5, 5.5f),
                        Expression.stop(18.5, 10f)
                    )),
                    lineCap("round"),
                    lineJoin("round")
                ),
            ROAD_SELECTED_ROUTE_SHADOW_LAYER_ID
        )
    }
    if (style.getLayer(ROAD_SELECTED_ROUTE_ENDPOINTS_LAYER_ID) == null) {
        style.addLayerAbove(
            CircleLayer(ROAD_SELECTED_ROUTE_ENDPOINTS_LAYER_ID, ROAD_SELECTED_ROUTES_SOURCE_ID)
                .withFilter(Expression.neq(Expression.get("kind"), Expression.literal("route")))
                .withProperties(
                    circleColor(Expression.toColor(Expression.get("routeColor"))),
                    circleRadius(6f),
                    circleStrokeColor(Color.WHITE),
                    circleStrokeWidth(2.5f)
                ),
            ROAD_SELECTED_ROUTE_LINE_LAYER_ID
        )
    }
    style.getLayer(ROAD_SELECTED_ROUTE_ENDPOINT_LABELS_LAYER_ID)?.let(style::removeLayer)

}

private fun installRealtimeRoadLayers(style: Style) {
    val realtimeFilter = Expression.eq(Expression.get("isRealtime"), Expression.literal(true))
    // 6. 실시간 산책로 (슬림하고 단정한 두께)
    if (style.getLayer(ROAD_REALTIME_SHADOW_LAYER_ID) == null) {
        style.addBelowRoadMarkers(
            LineLayer(ROAD_REALTIME_SHADOW_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                .withFilter(realtimeFilter)
                .withProperties(
                    lineColor(Color.argb(85, 45, 35, 25)),
                    lineWidth(roadCasingWidthExpression(isHighlight = false)),
                    lineCap("round"),
                    lineJoin("round")
                )
        )
    }
    if (style.getLayer(ROAD_REALTIME_LINE_LAYER_ID) == null) {
        style.addLayerAbove(
            LineLayer(ROAD_REALTIME_LINE_LAYER_ID, ROAD_SEGMENTS_SOURCE_ID)
                .withFilter(realtimeFilter)
                .withProperties(
                    lineColor(Expression.toColor(Expression.get("color"))),
                    lineOpacity(1.0f),
                    lineWidth(roadFillWidthExpression(isHighlight = false)),
                    lineCap("round"),
                    lineJoin("round")
                ),
            ROAD_REALTIME_SHADOW_LAYER_ID
        )
    }

}

/**
 * 도로 폭(Thickness) 계산식.
 *
 * MapLibre의 lineWidth는 화면 밀도(displayDensity)가 자동 적용되는 dp 단위입니다.
 * 5단계 도로망(오솔길 6f ~ 대로 28f)의 위계를 유지하면서도,
 * 모바일 화면에서 부담스럽지 않고 섬세한 두께로 렌더링합니다:
 * - Casing (외곽 연석 / 선택 시 그림자): 전체 도로의 바탕 틀 (줌 17 기준 4.5dp ~ 13dp)
 * - Fill (화이트 보도 / 선택 시 경로 색 채움): 노면 채움 (줌 17 기준 3.2dp ~ 10.5dp)
 */
private fun roadCasingWidthExpression(isHighlight: Boolean = false): Expression {
    val roadWidth = Expression.toNumber(Expression.get("lineWidth"))
    val extra = if (isHighlight) 2.2 else 0.0
    return Expression.interpolate(
        Expression.linear(), Expression.zoom(),
        Expression.stop(11.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.12)), Expression.literal(1.2 + extra * 0.4))),
        Expression.stop(14.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.22)), Expression.literal(1.8 + extra * 0.7))),
        Expression.stop(17.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.34)), Expression.literal(2.4 + extra)))
    )
}

private fun roadFillWidthExpression(isHighlight: Boolean = false): Expression {
    val roadWidth = Expression.toNumber(Expression.get("lineWidth"))
    val extra = if (isHighlight) 1.2 else 0.0
    return Expression.interpolate(
        Expression.linear(), Expression.zoom(),
        Expression.stop(11.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.09)), Expression.literal(0.8 + extra * 0.4))),
        Expression.stop(14.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.18)), Expression.literal(1.2 + extra * 0.7))),
        Expression.stop(17.0, Expression.sum(Expression.product(roadWidth, Expression.literal(0.28)), Expression.literal(1.6 + extra)))
    )
}
