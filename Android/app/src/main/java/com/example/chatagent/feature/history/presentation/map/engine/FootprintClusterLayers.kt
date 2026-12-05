package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.PointF
import android.graphics.Typeface
import com.example.chatagent.platform.map.route.HistoryDistanceClusters
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private data class FootprintBand(val name: String, val radius: Double, val minZoom: Float, val maxZoom: Float)
private val footprintBands = listOf(
    FootprintBand("wide", 5000.0, 0f, 13f),
    FootprintBand("far", 2000.0, 13f, 14f),
    FootprintBand("near", 200.0, 14f, 15.01f)
)
internal const val SAVED_FOOTPRINT_PREFIX = "saved-footprints"
internal const val STAY_FOOTPRINT_PREFIX = "stay-footprints"

/** Cluster display points, retaining representative properties for a single-point tap. */
internal fun footprintClusters(features: FeatureCollection, radius: Double): FeatureCollection {
    val originals = features.features().orEmpty().associateBy { feature ->
        if (feature.hasProperty("suggestionId")) feature.getStringProperty("suggestionId")
        else "${feature.getStringProperty("recordId")}:${feature.getStringProperty("memoId")}"
    }
    val points = originals.mapNotNull { (id, feature) ->
        (feature.geometry() as? Point)?.let { MapLibreHistoryPoint(id,
            com.google.android.gms.maps.model.LatLng(it.latitude(), it.longitude()), 0, 1) }
    }
    return FeatureCollection.fromFeatures(HistoryDistanceClusters.build(points, radius).features().orEmpty().map { cluster ->
        val original = originals.getValue(cluster.getStringProperty("pointId"))
        Feature.fromGeometry(cluster.geometry(), original.properties()?.deepCopy()).apply {
            addNumberProperty("footprintCount", cluster.getNumberProperty("history_count"))
        }
    })
}

internal fun updateFootprintClusters(
    style: Style, prefix: String, features: FeatureCollection, singleImage: String,
    density: Float, color: Int, opacity: Float, belowLayer: String
) {
    footprintBands.forEach { band ->
        val id = "$prefix-${band.name}"
        val clusters = footprintClusters(features, band.radius)
        clusters.features().orEmpty().forEach { feature ->
            val count = feature.getNumberProperty("footprintCount").toInt()
            val imageId = if (count == 1) singleImage else "$prefix-count-$count-$color"
            feature.addStringProperty("footprintImageId", imageId)
            if (count > 1 && style.getImage(imageId) == null) {
                style.addImage(imageId, createRoadClusterBitmap(count, density, Typeface.DEFAULT_BOLD, color))
            }
        }
        upsertMapGeoJson(style, id, clusters)
        if (style.getLayer(id) == null) {
            val layer = SymbolLayer(id, id)
            if (style.getLayer(belowLayer) != null) style.addLayerBelow(layer, belowLayer) else style.addLayer(layer)
        }
        style.getLayer(id)?.apply {
            setMinZoom(band.minZoom)
            setMaxZoom(band.maxZoom)
            setProperties(iconImage(Expression.get("footprintImageId")), iconAnchor("center"),
                iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                    Expression.stop(10, 0.4f), Expression.stop(13, 0.55f), Expression.stop(15, 0.7f))),
                iconOpacity(opacity), iconAllowOverlap(true), iconIgnorePlacement(true))
        }
    }
}

internal fun renderedFootprint(map: MapLibreMap, point: PointF, baseLayer: String, prefix: String): Feature? =
    map.queryRenderedFeatures(point, baseLayer, *footprintBands.map { "$prefix-${it.name}" }.toTypedArray()).firstOrNull()

/** Camera clusters expand without selecting or modifying their underlying place groups. */
internal fun expandFootprintCluster(map: MapLibreMap, feature: Feature): Boolean {
    if (!feature.hasProperty("footprintCount") || feature.getNumberProperty("footprintCount").toInt() <= 1) return false
    val point = feature.geometry() as? Point ?: return false
    val zoom = when {
        map.cameraPosition.zoom < 13 -> 13.5
        map.cameraPosition.zoom < 14 -> 14.5
        else -> 15.5
    }
    map.animateCamera(CameraUpdateFactory.newLatLngZoom(
        org.maplibre.android.geometry.LatLng(point.latitude(), point.longitude()), zoom), 400)
    return true
}
