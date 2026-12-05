package com.example.chatagent.platform.map.route

import androidx.compose.ui.graphics.Color
import com.google.android.gms.maps.model.LatLng

/** Road tiers based on distinct walk records passing within the local 20m corridor. */
enum class RoadDensityTier(
    val level: Int,
    val minPassCount: Int,
    val title: String,
    val lineWidth: Float
) {
    TRAIL(1, 1, "오솔길", 10f),
    LANE(2, 2, "골목길", 14f),
    WALKWAY(3, 3, "산책로", 19f),
    STREET(4, 4, "거리", 25f),
    AVENUE(5, 5, "대로", 32f)
}

data class DensityRoadSegment(
    val recordId: String,
    val points: List<LatLng>,
    val tier: RoadDensityTier,
    val color: Color,
    val isSelected: Boolean
)

