package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Typeface
import com.example.chatagent.feature.map.domain.Neighborhood
import com.example.chatagent.feature.map.domain.formatNeighborhoodRadius
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.*

private const val LABEL_SOURCE = "frequent-neighborhoods"
private const val LABEL_LAYER = "frequent-neighborhood-labels"
private const val RADIUS_SOURCE = "frequent-neighborhood-radii"
private const val RADIUS_FILL = "frequent-neighborhood-radius-fill"
private const val RADIUS_LINE = "frequent-neighborhood-radius-line"

internal fun updateNeighborhoodLayer(style: Style, groups: List<Neighborhood>, density: Float, color: Int) {
    val active = groups.filter { it.recordIds.isNotEmpty() }
    val radii = active.filter { it.radiusMeters.isFinite() && it.radiusMeters > 0.0 }
        .map { group -> Feature.fromGeometry(Polygon.fromLngLats(listOf(radiusRing(group)))) }
    upsertMapGeoJson(style, RADIUS_SOURCE, FeatureCollection.fromFeatures(radii))
    if (style.getLayer(RADIUS_FILL) == null) {
        style.addLayer(FillLayer(RADIUS_FILL, RADIUS_SOURCE).withProperties(
            fillColor(color), fillOpacity(0.09f), fillAntialias(true)))
    }
    if (style.getLayer(RADIUS_LINE) == null) {
        style.addLayer(LineLayer(RADIUS_LINE, RADIUS_SOURCE).withProperties(
            lineColor(color), lineOpacity(0.75f), lineWidth(2f)))
    }
    val features = active.map { group ->
        // A stable image ID replaces the existing image when the alias/count changes.
        val imageId = "neighborhood-${group.id}"
        style.addImage(imageId, labelBitmap(group, density, color))
        Feature.fromGeometry(Point.fromLngLat(group.anchor.longitude, group.anchor.latitude)).apply {
            addStringProperty("neighborhoodId", group.id)
            addStringProperty("image", imageId)
        }
    }
    upsertMapGeoJson(style, LABEL_SOURCE, FeatureCollection.fromFeatures(features))
    val existingLayer = style.getLayer(LABEL_LAYER)
    if (existingLayer == null) {
        style.addLayer(SymbolLayer(LABEL_LAYER, LABEL_SOURCE).withProperties(
            iconImage(Expression.get("image")), iconAllowOverlap(false), iconIgnorePlacement(false)
        ).apply { setMinZoom(10.5f); setMaxZoom(22.0f) })
    }
}

private fun labelBitmap(group: Neighborhood, density: Float, color: Int): Bitmap {
    val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * density; typeface = Typeface.DEFAULT_BOLD; this.color = color
    }
    val subtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11 * density; this.color = 0xFF555555.toInt() }
    val speed = when (group.speedRegime) {
        "slow_medium" -> "걷기"
        "medium_fast" -> "비걷기"
        else -> ""
    }
    val detail = "$speed · 반경 ${formatNeighborhoodRadius(group.radiusMeters)} · 경로 ${group.recordIds.size}개"
    val width = ceilToInt(maxOf(title.measureText(group.name), subtitle.measureText(detail)) + 24 * density)
    val height = ceilToInt(52 * density)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawRoundRect(1f, 1f, width - 1f, height - 1f, 12 * density, 12 * density,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xF5FFFFFF.toInt() })
        canvas.drawRoundRect(1f, 1f, width - 1f, height - 1f, 12 * density, 12 * density,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; style = Paint.Style.STROKE; strokeWidth = density
            })
        canvas.drawText(group.name, (width - title.measureText(group.name)) / 2, 22 * density, title)
        canvas.drawText(detail, (width - subtitle.measureText(detail)) / 2, 40 * density, subtitle)
    }
}

private fun ceilToInt(value: Float) = kotlin.math.ceil(value.toDouble()).toInt()

private fun radiusRing(group: Neighborhood): List<Point> {
    val latitude = Math.toRadians(group.anchor.latitude)
    val longitude = Math.toRadians(group.anchor.longitude)
    val angular = group.radiusMeters / 6_371_008.8
    val ring = (0 until 64).map { index ->
        val bearing = 2.0 * Math.PI * index / 64
        val nextLatitude = asin(sin(latitude) * cos(angular) +
            cos(latitude) * sin(angular) * cos(bearing))
        val nextLongitude = longitude + atan2(sin(bearing) * sin(angular) * cos(latitude),
            cos(angular) - sin(latitude) * sin(nextLatitude))
        Point.fromLngLat(Math.toDegrees(nextLongitude), Math.toDegrees(nextLatitude))
    }
    return ring + ring.first()
}

internal fun handleNeighborhoodTap(map: MapLibreMap, point: PointF, onClick: (String) -> Unit): Boolean {
    // Fully transparent labels should not consume route taps at the zoom endpoints.
    val zoom = map.cameraPosition.zoom
    if (zoom < 10.5 || zoom >= 22.0) return false
    val feature = map.queryRenderedFeatures(point, LABEL_LAYER).firstOrNull() ?: return false
    onClick(feature.getStringProperty("neighborhoodId"))
    return true
}
