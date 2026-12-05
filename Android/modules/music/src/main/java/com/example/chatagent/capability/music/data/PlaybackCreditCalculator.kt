package com.example.chatagent.capability.music.data

data class PlaybackInterval(
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long?,
    val playCount: Int
)

/** Prevents one real playback from being counted once by walk capture and again by analysis. */
object PlaybackCreditCalculator {
    fun creditedWalkPlayCount(
        observedPlayCount: Int,
        walkStartedAtEpochMs: Long,
        walkEndedAtEpochMs: Long?,
        analysisPlaybacks: List<PlaybackInterval>
    ): Int {
        val walkEnd = walkEndedAtEpochMs ?: Long.MAX_VALUE
        val overlappingAnalysisCount = analysisPlaybacks
            .filter { analysis ->
                analysis.startedAtEpochMs <= walkEnd &&
                    (analysis.endedAtEpochMs ?: Long.MAX_VALUE) >= walkStartedAtEpochMs
            }
            .sumOf { it.playCount.coerceAtLeast(0) }
        return (observedPlayCount.coerceAtLeast(0) - overlappingAnalysisCount).coerceAtLeast(0)
    }
}
