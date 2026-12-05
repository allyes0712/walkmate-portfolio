package com.example.chatagent.platform.map.engine

import com.example.chatagent.platform.map.engine.MapLibrePrototypeConfig
import com.example.chatagent.platform.map.engine.MapStyleConfig

import com.google.android.gms.maps.model.LatLng

// TEST: MapLibre territory prototype
data class MapStyleConfig(val styleUri: String)

// TEST: MapLibre territory prototype
object MapLibrePrototypeConfig {
    val TEST_MAP_CENTER = LatLng(37.4784, 126.9516)
    // TEST: MapLibre and Google Maps use different visual scale conventions.
    // TEST: Match the existing Google view's fixed 0.50 scale baseline.
    const val INITIAL_ZOOM = 16.0
    const val ROUTE_INITIAL_ZOOM = 16.0
    const val INITIAL_BEARING = 0.0
    const val CAMERA_TILT = 40.0
    const val DEBUG_TERRITORY_MAP = false
    val STYLE = MapStyleConfig(
        styleUri = "https://tiles.openfreemap.org/styles/liberty"
    )
}
