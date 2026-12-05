package com.example.chatagent.feature.history.presentation.map.engine

import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroups
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.example.chatagent.designsystem.theme.mapFootprintColor
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import com.example.chatagent.platform.map.route.SelectedHistoryRoute

internal const val ROUTE_MEMO_LAYER_ID = "route-memo-markers"
private const val SOURCE_ID = "route-memos"
private const val IMAGE_ID = "route-memo-footprints"
private const val COORDINATE_SOURCE_ID = "route-selected-coordinate"

internal fun routeCoordinateToGeoJson(position: com.google.android.gms.maps.model.LatLng?): FeatureCollection =
    FeatureCollection.fromFeatures(position?.let {
        listOf(Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)))
    }.orEmpty())

internal fun updateRouteCoordinateLayer(style: Style, features: FeatureCollection, color: Int, contentColor: Int) {
    upsertMapGeoJson(style, COORDINATE_SOURCE_ID, features)
    if (style.getLayer(COORDINATE_SOURCE_ID) == null) {
        style.addLayer(CircleLayer(COORDINATE_SOURCE_ID, COORDINATE_SOURCE_ID))
    }
    style.getLayer(COORDINATE_SOURCE_ID)?.setProperties(
        circleRadius(11f), circleColor(color), circleOpacity(0.75f),
        circleStrokeColor(contentColor), circleStrokeWidth(3f)
    )
}

internal fun routeMemosToGeoJson(routes: List<SelectedHistoryRoute>): FeatureCollection =
    FeatureCollection.fromFeatures(SavedRouteMemoGroups.group(routes.flatMap { route ->
        route.memos.map { SavedRouteMemo(route.id, it) }
    }).map { group ->
        val representative = group.entries.first()
        Feature.fromGeometry(Point.fromLngLat(group.position.longitude, group.position.latitude)).apply {
            addStringProperty("recordId", representative.recordId)
            addStringProperty("memoId", representative.memo.id)
            addNumberProperty("memoCount", group.entries.size)
        }
    })

internal fun updateRouteMemoLayer(style: Style, features: FeatureCollection, density: Float, pawBitmap: Bitmap, color: Int, contentColor: Int, pointLayerId: String) {
    upsertMapGeoJson(style, SOURCE_ID, features)
    val footprintColor = mapFootprintColor(androidx.compose.ui.graphics.Color(color)).toArgb()
    val imageId = "$IMAGE_ID-$footprintColor-$contentColor"
    if (style.getImage(imageId) == null) style.addImage(imageId, footprintMarker(density, pawBitmap, footprintColor, contentColor))
    if (style.getLayer(ROUTE_MEMO_LAYER_ID) == null) {
        val layer = SymbolLayer(ROUTE_MEMO_LAYER_ID, SOURCE_ID).withProperties(
            iconImage(imageId), iconAnchor("center"), iconAllowOverlap(true), iconIgnorePlacement(true)
        )
        if (style.getLayer(pointLayerId) != null) style.addLayerBelow(layer, pointLayerId)
        else style.addLayer(layer)
    }
    // The point layer can be recreated when marker visibility changes.
    val layers = style.layers
    val pointIndex = layers.indexOfFirst { it.id == pointLayerId }
    val memoIndex = layers.indexOfFirst { it.id == ROUTE_MEMO_LAYER_ID }
    if (pointIndex >= 0 && memoIndex > pointIndex) {
        style.getLayer(ROUTE_MEMO_LAYER_ID)?.let { layer ->
            style.removeLayer(layer)
            style.addLayerBelow(layer, pointLayerId)
        }
    }
    style.getLayer(ROUTE_MEMO_LAYER_ID)?.apply {
        setMinZoom(15.01f)
        setProperties(
            iconImage(imageId),
            iconSize(Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(15, 0.8f),
                Expression.stop(18, 1f),
                Expression.stop(20, 1.15f)
            ))
        )
    }
    updateFootprintClusters(style, SAVED_FOOTPRINT_PREFIX, features, imageId,
        density, footprintColor, 1f, ROUTE_MEMO_LAYER_ID)
}

/** Keep the supplied paw asset inside the circular route-memo marker. */
internal fun footprintMarker(density: Float, pawBitmap: Bitmap, color: Int, contentColor: Int): Bitmap {
    val size = (36 * density).toInt().coerceAtLeast(36)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.scale(size / 36f, size / 36f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.color = color
        canvas.drawCircle(18f, 18f, 16f, paint)
        paint.color = contentColor
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        canvas.drawCircle(18f, 18f, 16f, paint)
        paint.style = Paint.Style.FILL
        paint.colorFilter = PorterDuffColorFilter(contentColor, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(pawBitmap, null, RectF(6f, 6f, 30f, 30f), paint)
    }
}
