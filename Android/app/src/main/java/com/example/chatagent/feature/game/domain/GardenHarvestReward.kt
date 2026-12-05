package com.example.chatagent.feature.game.domain

/** The wallet receives exactly one resource type for each growth stage. */
data class GardenHarvestReward(val coins: Long = 0, val wood: Long = 0, val flowers: Long = 0) {
    val available get() = coins > 0 || wood > 0 || flowers > 0
}
