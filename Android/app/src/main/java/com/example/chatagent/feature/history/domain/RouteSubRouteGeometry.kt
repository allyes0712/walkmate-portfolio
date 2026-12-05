package com.example.chatagent.feature.history.domain

import com.google.android.gms.maps.model.LatLng
import kotlin.math.floor

/** Adjacent sub-routes share the interpolated source-route boundary. */
fun RouteSubRoute.coordinates(source: List<LatLng>): List<LatLng> {
    if (source.size < 2 || startPosition < 0 || endPosition > source.lastIndex || startPosition >= endPosition) return emptyList()
    fun point(position: Double): LatLng {
        if (position >= source.lastIndex) return source.last()
        val index = floor(position).toInt()
        val fraction = position - index
        val a = source[index]
        val b = source[index + 1]
        return LatLng(a.latitude + (b.latitude - a.latitude) * fraction,
            a.longitude + (b.longitude - a.longitude) * fraction)
    }
    return buildList {
        add(point(startPosition))
        for (index in floor(startPosition).toInt() + 1 until endPosition.toInt() + 1) {
            if (index < endPosition) add(source[index])
        }
        add(point(endPosition))
    }
}
