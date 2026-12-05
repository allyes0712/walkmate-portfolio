package com.example.chatagent.capability.music.analysis

data class MoodWindowPlan(
    val window: MoodAnalysisWindow,
    val startMs: Long,
    val durationSeconds: Int
)

/** Chooses a bounded set of representative YAMNet windows from media duration. */
object MoodAnalysisPlanner {
    const val SHORT_TRACK_MAX_MS = 180_000L
    const val MIN_DURATION_MS = 30_000L

    fun create(durationMs: Long?): List<MoodWindowPlan> {
        if (durationMs != null && durationMs < MIN_DURATION_MS) return emptyList()
        if (durationMs == null || durationMs <= SHORT_TRACK_MAX_MS) {
            val availableSeconds = durationMs
                ?.let { ((it - FIXED_START_MS) / 1_000L).toInt() }
                ?.coerceAtMost(FIXED_DURATION_SECONDS)
                ?: FIXED_DURATION_SECONDS
            if (availableSeconds < MIN_WINDOW_SECONDS) return emptyList()
            return listOf(
                MoodWindowPlan(
                    window = MoodAnalysisWindow.FIXED_20_TO_40,
                    startMs = FIXED_START_MS,
                    durationSeconds = availableSeconds
                )
            )
        }
        return listOf(
            MoodAnalysisWindow.PERCENT_20 to 0.20,
            MoodAnalysisWindow.PERCENT_40 to 0.40,
            MoodAnalysisWindow.PERCENT_60 to 0.60
        ).map { (window, fraction) ->
            MoodWindowPlan(
                window = window,
                startMs = (durationMs * fraction).toLong(),
                durationSeconds = PERCENT_WINDOW_SECONDS
            )
        }
    }

    private const val FIXED_START_MS = 20_000L
    private const val FIXED_DURATION_SECONDS = 20
    private const val MIN_WINDOW_SECONDS = 10
    private const val PERCENT_WINDOW_SECONDS = 10
}
