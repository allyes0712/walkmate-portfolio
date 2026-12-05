package com.example.chatagent.feature.history.presentation.map.engine

import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection

internal fun upsertMapGeoJson(style: Style, id: String, features: FeatureCollection) {
    val source = style.getSourceAs<GeoJsonSource>(id)
    if (source == null) {
        style.addSource(GeoJsonSource(id, features))
    } else {
        source.setGeoJson(features)
    }
}
