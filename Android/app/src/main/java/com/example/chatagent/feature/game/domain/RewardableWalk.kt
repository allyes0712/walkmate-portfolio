package com.example.chatagent.feature.game.domain

/** Only the history fields needed by the game; no dependency on the history feature. */
data class RewardableWalk(
    val recordId: String,
    val durationSeconds: Long,
    val fastIntervals: List<WalkTimeInterval> = emptyList(),
    val distanceMeters: Double = 0.0
)

data class WalkTimeInterval(val startEpochMs: Long, val endEpochMs: Long)
