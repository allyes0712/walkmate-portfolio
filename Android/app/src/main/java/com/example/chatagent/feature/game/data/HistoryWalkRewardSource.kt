package com.example.chatagent.feature.game.data

import com.example.chatagent.feature.game.domain.RewardableWalk
import com.example.chatagent.feature.game.domain.WalkTimeInterval
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Adapts history changes; filtering and field mapping are separate from reward calculation. */
class HistoryWalkRewardSource(records: Flow<List<HistoryItem>>) {
    val walks: Flow<List<RewardableWalk>> = records.map { history -> history.mapNotNull(::mapRecord) }

    companion object {
        internal fun mapRecord(record: HistoryItem): RewardableWalk? {
            if (!record.isWalkRecord || record.id.isBlank()) return null
            return RewardableWalk(
                recordId = record.id,
                durationSeconds = record.walkDurationSeconds,
                distanceMeters = record.walkDistanceMeters.toDouble(),
                fastIntervals = record.subRoutes.filter { it.speedRegime.equals("fast", ignoreCase = true) }
                    .map { WalkTimeInterval(it.startEpochMs, it.endEpochMs) }
            )
        }
    }
}
