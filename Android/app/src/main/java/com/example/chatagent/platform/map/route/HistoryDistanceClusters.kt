package com.example.chatagent.platform.map.route

import com.example.chatagent.platform.map.route.HistoryDistanceClusters
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.google.android.gms.maps.model.LatLng

import kotlin.math.*
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// TEST: Fixed ground-distance clusters, independent of camera pixels.
object HistoryDistanceClusters {
    fun build(points: List<MapLibreHistoryPoint>, radiusMeters: Double): FeatureCollection {
        return FeatureCollection.fromFeatures(buildPoints(points, radiusMeters).map { point ->
            Feature.fromGeometry(Point.fromLngLat(point.position.longitude, point.position.latitude)).apply {
                addStringProperty("pointId", point.id)
                addNumberProperty("history_count", point.count)
                addStringProperty("clusterImageId", "road-cluster-${point.count}")
            }
        })
    }

    /** Returns 3D anchors grouped with the same distance bands as the map layers. */
    fun buildForZoom(points: List<MapLibreHistoryPoint>, zoom: Float): List<MapLibreHistoryPoint> =
        when {
            zoom <= 13f -> buildPoints(points, 5000.0)
            zoom <= 14f -> buildPoints(points, 2000.0)
            zoom <= 15f -> buildPoints(points, 200.0)
            else -> points
        }

    private fun buildPoints(
        points: List<MapLibreHistoryPoint>,
        radiusMeters: Double
    ): List<MapLibreHistoryPoint> {
        val groups = mutableListOf<MutableList<MapLibreHistoryPoint>>()
        points.sortedBy { it.id }.forEach { point ->
            val group = groups.firstOrNull { distance(it.first(), point) <= radiusMeters }
            if (group == null) groups.add(mutableListOf(point)) else group.add(point)
        }
        return groups.map { group ->
            val anchor = group.first()
            anchor.copy(
                // A cluster must stay inside the area occupied by its records.
                // Using the first ID's coordinate could leave the 3D object off
                // screen even while most of the clustered routes were visible.
                position = LatLng(
                    group.map { it.position.latitude }.average(),
                    group.map { it.position.longitude }.average()
                ),
                count = group.sumOf { it.count },
                colors = group.flatMap { it.colors },
                hasPhotoColor = group.any { it.hasPhotoColor }
            )
        }
    }

    private fun distance(a: MapLibreHistoryPoint, b: MapLibreHistoryPoint): Double {
        val lat1 = Math.toRadians(a.position.latitude)
        val lat2 = Math.toRadians(b.position.latitude)
        val dLon = Math.toRadians(b.position.longitude - a.position.longitude)
        val h = sin((lat2 - lat1) / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 6371008.8 * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
