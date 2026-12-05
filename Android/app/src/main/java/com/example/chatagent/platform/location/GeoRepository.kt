package com.example.chatagent.platform.location

// TEST: MapLibre territory prototype
data class GeoTileKey(val z: Int, val x: Int, val y: Int)

// TEST: MapLibre territory prototype
data class GeoRegionData(
    val key: GeoTileKey,
    val sourceUri: String? = null
)

// TEST: MapLibre territory prototype
interface GeoRepository {
    suspend fun getRegion(key: GeoTileKey): GeoRegionData?
}

// TEST: MapLibre territory prototype
class LocalPrototypeGeoRepository : GeoRepository {
    override suspend fun getRegion(key: GeoTileKey): GeoRegionData = GeoRegionData(key)
}
