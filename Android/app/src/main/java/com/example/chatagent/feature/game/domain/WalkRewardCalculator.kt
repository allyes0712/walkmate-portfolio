package com.example.chatagent.feature.game.domain

/** Excludes the union of valid fast intervals, then rounds down fractional coins. */
object WalkRewardCalculator {
    private const val MILLIS_PER_GOLD = 60_000L / GardenEconomy.WALK_GOLD_PER_MINUTE

    fun calculate(record: RewardableWalk): WalkReward? {
        if (record.recordId.isBlank()) return null
        val totalMillis = record.durationSeconds.coerceIn(0, Long.MAX_VALUE / 1_000) * 1_000
        val fastIntervals = record.fastIntervals.asSequence()
            .filter { it.startEpochMs >= 0 && it.endEpochMs > it.startEpochMs }
            .map { it.startEpochMs to it.endEpochMs }
            .sortedBy { it.first }.toList()
        var excludedMillis = 0L
        var start = 0L
        var end = 0L
        fun excludeInterval() {
            excludedMillis += minOf(end - start, totalMillis - excludedMillis)
        }
        // Merge overlaps so duplicate or overlapping classifications never subtract time twice.
        for ((left, right) in fastIntervals) {
            if (left > end) {
                excludeInterval()
                start = left
                end = right
            } else {
                end = maxOf(end, right)
            }
        }
        excludeInterval()
        val energy = if (record.distanceMeters.isFinite() && record.distanceMeters > 0) {
            (record.distanceMeters / GardenEconomy.DISTANCE_UNIT_METERS * GardenEconomy.WALK_ENERGY_PER_DISTANCE_UNIT).toLong()
        } else 0L
        return WalkReward(record.recordId, (totalMillis - excludedMillis) / MILLIS_PER_GOLD, energy)
    }
}
