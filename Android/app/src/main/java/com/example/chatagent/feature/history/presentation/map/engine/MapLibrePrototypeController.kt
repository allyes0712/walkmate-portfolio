package com.example.chatagent.feature.history.presentation.map.engine

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.chatagent.platform.map.engine.MapLibreCameraSnapshot
import com.example.chatagent.platform.map.engine.MapLibrePrototypeConfig
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap

class MapLibrePrototypeController internal constructor() {
    internal var map: MapLibreMap? = null
    var mapView: View? = null
    internal var routeTapHandler: ((Float, Float) -> Boolean)? = null

    /** The 3D overlay uses the same route hit test as a native map tap. */
    fun handleRouteTap(x: Float, y: Float): Boolean = routeTapHandler?.invoke(x, y) ?: false
    var zoom by mutableFloatStateOf(0f)
        private set

    internal fun attach(map: MapLibreMap, mapView: View? = null) {
        this.map = map
        this.mapView = mapView
        zoom = map.cameraPosition.zoom.toFloat()
        map.addOnCameraIdleListener {
            zoom = map.cameraPosition.zoom.toFloat()
        }
    }

    fun zoomIn() {
        map?.animateCamera(CameraUpdateFactory.zoomIn(), 250)
    }

    fun zoomOut() {
        map?.animateCamera(CameraUpdateFactory.zoomOut(), 250)
    }

    fun moveTo(
        position: com.google.android.gms.maps.model.LatLng,
        zoom: Double? = null,
        bearing: Float? = null,
        durationMs: Int = 600
    ) {
        val map = map ?: return
        val targetZoom = zoom ?: map.cameraPosition.zoom
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(position.latitude, position.longitude))
                    .zoom(targetZoom)
                    .tilt(MapLibrePrototypeConfig.CAMERA_TILT)
                    .bearing(bearing?.toDouble() ?: map.cameraPosition.bearing)
                    .build()
            ),
            durationMs
        )
    }

    fun fitAround(position: com.google.android.gms.maps.model.LatLng, radiusMeters: Double,
                  paddingPx: Int = 96, durationMs: Int = 600) {
        fitAreas(listOf(position to radiusMeters), paddingPx, durationMs)
    }

    fun fitAreas(areas: List<Pair<com.google.android.gms.maps.model.LatLng, Double>>,
                 paddingPx: Int = 96, durationMs: Int = 600) {
        val map = map ?: return
        if (areas.isEmpty()) return
        val builder = LatLngBounds.Builder()
        for ((position, radiusMeters) in areas) {
            val radius = radiusMeters.coerceAtLeast(80.0)
            val latitudeDelta = Math.toDegrees(radius / 6_371_008.8)
            val longitudeDelta = Math.toDegrees(radius /
                (6_371_008.8 * kotlin.math.cos(Math.toRadians(position.latitude)).coerceAtLeast(0.01)))
            builder.include(LatLng(position.latitude - latitudeDelta, position.longitude - longitudeDelta))
            builder.include(LatLng(position.latitude + latitudeDelta, position.longitude + longitudeDelta))
        }
        val bounds = builder.build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx), durationMs)
    }

    /** Fit a selected walk into the map area above a bottom card. */
    fun fitRouteAboveCard(
        points: List<com.google.android.gms.maps.model.LatLng>,
        cardHeightPx: Int,
        bottomNavigationPx: Int,
        density: Float,
        durationMs: Int = 600
    ) {
        val map = map ?: return
        val view = mapView ?: return
        if (view.width <= 0 || view.height <= 0) return
        val valid = points.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0
        }
        if (valid.size < 2) return
        val minLatitude = valid.minOf { it.latitude }
        val maxLatitude = valid.maxOf { it.latitude }
        val minLongitude = valid.minOf { it.longitude }
        val maxLongitude = valid.maxOf { it.longitude }
        val latitudeMargin = ((maxLatitude - minLatitude) * 0.03).coerceAtLeast(0.00015)
        val longitudeMargin = ((maxLongitude - minLongitude) * 0.03).coerceAtLeast(0.00015)
        val bounds = LatLngBounds.Builder()
            .include(LatLng((minLatitude - latitudeMargin).coerceAtLeast(-85.0),
                (minLongitude - longitudeMargin).coerceAtLeast(-180.0)))
            .include(LatLng((maxLatitude + latitudeMargin).coerceAtMost(85.0),
                (maxLongitude + longitudeMargin).coerceAtMost(180.0)))
            .build()
        val side = (24 * density).toInt()
        val top = (96 * density).toInt()
        val requestedBottom = cardHeightPx + bottomNavigationPx + (40 * density).toInt()
        val bottom = requestedBottom.coerceAtMost((view.height - top - (64 * density).toInt()).coerceAtLeast(0))
        map.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, 0.0, 0.0, side, top, side, bottom),
            durationMs
        )
    }

    fun toScreenLocation(
        position: com.google.android.gms.maps.model.LatLng
    ): android.graphics.PointF? = map?.projection?.toScreenLocation(
        LatLng(position.latitude, position.longitude)
    )

    val bearing: Float
        get() = map?.cameraPosition?.bearing?.toFloat() ?: 0f

    /**
     * Read directly from MapLibre so Filament can follow an in-progress pinch,
     * rotate, or tilt gesture instead of waiting for the camera-idle callback.
     */
    val cameraSnapshot: MapLibreCameraSnapshot?
        get() = map?.cameraPosition?.let { camera ->
            MapLibreCameraSnapshot(
                zoom = camera.zoom.toFloat(),
                bearing = camera.bearing.toFloat(),
                tilt = camera.tilt.toFloat()
            )
        }
}

@Composable
fun rememberMapLibrePrototypeController(): MapLibrePrototypeController =
    remember { MapLibrePrototypeController() }
