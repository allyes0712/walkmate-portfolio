package com.example.chatagent.platform.map.engine

import com.google.android.gms.maps.model.LatLng

data class MapLibreCameraSnapshot(
    val zoom: Float,
    val bearing: Float,
    val tilt: Float
)
