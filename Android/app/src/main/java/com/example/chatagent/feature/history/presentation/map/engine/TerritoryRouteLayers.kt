package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Color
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
import org.maplibre.android.style.layers.PropertyFactory.lineWidth

internal fun installTerritoryRouteLayers(style: Style, routeOnly: Boolean) {
    installTerritoryRoadSegments(style, routeOnly)
    installTerritoryRealtimeRoute(style)
    installTerritorySelectedRoutes(style)
}

private fun installTerritoryRoadSegments(style: Style, routeOnly: Boolean) {
    // MapLibre 길뷰 도로 세그먼트. Google 길뷰의 밀도 결과를 그대로 렌더링한다.
    if (routeOnly && style.getLayer("history-road-segment-fill") == null) {
        val segmentWidth = Expression.toNumber(Expression.get("lineWidth"))
        val zoomWidth = Expression.interpolate(
            Expression.linear(), Expression.zoom(),
            Expression.stop(12.0, Expression.product(segmentWidth, Expression.literal(0.65))),
            Expression.stop(18.0, Expression.product(segmentWidth, Expression.literal(1.25)))
        )
        val normalFilter = Expression.eq(Expression.get("selected"), Expression.literal(false))
        val selectedFilter = Expression.eq(Expression.get("selected"), Expression.literal(true))
        fun addRoadLayer(layer: LineLayer) = style.addLayerBelow(layer, HISTORY_POINT_LAYER_ID)
        addRoadLayer(
            LineLayer("history-road-segment-casing", "history-road-segments")
                .withFilter(normalFilter)
                .withProperties(lineColor(Color.rgb(185, 185, 185)), lineWidth(Expression.sum(zoomWidth, Expression.literal(3.0))),
                    lineCap("round"),
                    lineJoin("round"))
        )
        addRoadLayer(
            LineLayer("history-road-segment-fill", "history-road-segments")
                .withFilter(normalFilter)
                .withProperties(lineColor(Color.WHITE), lineWidth(zoomWidth),
                    lineCap("round"),
                    lineJoin("round"))
        )
        addRoadLayer(
            LineLayer("history-road-selected-casing", "history-road-segments")
                .withFilter(selectedFilter)
                .withProperties(lineColor(Color.argb(90, 0, 0, 0)), lineWidth(Expression.sum(zoomWidth, Expression.literal(7.0))),
                    lineCap("round"),
                    lineJoin("round"))
        )
        addRoadLayer(
            LineLayer("history-road-selected-fill", "history-road-segments")
                .withFilter(selectedFilter)
                .withProperties(lineColor(Expression.toColor(Expression.get("segmentColor"))), lineWidth(Expression.sum(zoomWidth, Expression.literal(4.0))),
                    lineCap("round"),
                    lineJoin("round"))
        )
    }

}

private fun installTerritoryRealtimeRoute(style: Style) {
    // Realtime route overlay (산책 중 실시간 이동 경로)
    if (style.getLayer("realtime-route-line") == null) {
        val routeFilter = Expression.eq(Expression.get("kind"), Expression.literal("route"))
        style.addLayerBelow(
            LineLayer("realtime-route-shadow", "realtime-history-routes").withFilter(routeFilter).withProperties(
                lineColor(Color.argb(80, 0, 0, 0)),
                lineWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(13.5, 8f),
                    Expression.stop(18.5, 14f))),
                lineCap("round"),
                lineJoin("round")
            ), HISTORY_POINT_LAYER_ID
        )
        style.addLayerBelow(
            LineLayer("realtime-route-line", "realtime-history-routes").withFilter(routeFilter).withProperties(
                lineColor(Expression.toColor(Expression.get("routeColor"))),
                lineWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(13.5, 5f),
                    Expression.stop(18.5, 9f))),
                lineCap("round"),
                lineJoin("round")
            ), HISTORY_POINT_LAYER_ID
        )
    }

}

private fun installTerritorySelectedRoutes(style: Style) {
    // Saved route overlays sit above the basemap/territory and below History pins.
    if (style.getLayer("selected-route-line") == null) {
        val routeFilter = Expression.eq(Expression.get("kind"), Expression.literal("route"))
        style.addLayerBelow(
            LineLayer("selected-route-shadow", "selected-history-routes").withFilter(routeFilter).withProperties(
                lineColor(Color.argb(80, 0, 0, 0)),
                lineWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(13.5, 8f),
                    Expression.stop(18.5, 15f))),
                lineCap("round"),
                lineJoin("round")
            ), HISTORY_POINT_LAYER_ID
        )
        style.addLayerBelow(
            LineLayer("selected-route-line", "selected-history-routes").withFilter(routeFilter).withProperties(
                lineColor(Expression.toColor(Expression.get("routeColor"))),
                lineWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(13.5, 5.5f),
                    Expression.stop(18.5, 10f))),
                lineCap("round"),
                lineJoin("round")
            ), HISTORY_POINT_LAYER_ID
        )
        style.addLayerBelow(
            CircleLayer("selected-route-endpoints", "selected-history-routes")
                .withFilter(Expression.neq(Expression.get("kind"), Expression.literal("route")))
                .withProperties(circleColor(Expression.toColor(Expression.get("routeColor"))),
                    circleRadius(6f), circleStrokeColor(Color.WHITE), circleStrokeWidth(2.5f)),
            HISTORY_POINT_LAYER_ID
        )
        style.getLayer("selected-route-endpoint-labels")?.let(style::removeLayer)
    }

}
