package com.example.chatagent.feature.history.domain

/** Shared boundaries for walking and nonwalking route evidence. */
object WalkSpeedClassification {
    const val FAST_THRESHOLD_KMH = 10.0
    const val MAX_OBSERVED_GAP_MS = 120_000L

    fun isFast(speedMps: Double): Boolean = speedMps * 3.6 >= FAST_THRESHOLD_KMH
}
