package com.example.chatagent.feature.chat.retrieval.temporal

data class TemporalQuery(
    val hardStartTimestamp: Long? = null,
    val hardEndTimestamp: Long? = null,
    val hourRange: IntRange? = null,
    val clockStartMinuteOfDay: Int? = null,
    val clockEndMinuteOfDay: Int? = null,
    val recencyHint: RecencyHint = RecencyHint.NONE,
    val dateScope: TemporalScope? = null,
    val timeScope: TemporalScope? = null,
    val recurringWeekdays: Set<Int> = emptySet(),
    val daysOfMonth: Set<Int> = emptySet(),
    /** The model's mode and the mode actually used after applying QExtractor scope. */
    val modeResolutions: List<TemporalModeResolution> = emptyList(),
    val conflict: Boolean = false
) {
    val recencyRequested: Boolean get() = recencyHint != RecencyHint.NONE

    fun matchesTimestamp(timestamp: Long): Boolean {
        if (conflict) return false
        if (hardStartTimestamp != null && timestamp < hardStartTimestamp) return false
        if (hardEndTimestamp != null && timestamp >= hardEndTimestamp) return false
        val dateTime = java.time.Instant.ofEpochMilli(timestamp)
            .atZone(java.time.ZoneId.systemDefault())
        if (hourRange != null && dateTime.hour !in hourRange) return false
        val minuteOfDay = dateTime.hour * 60 + dateTime.minute
        if (clockStartMinuteOfDay != null && minuteOfDay < clockStartMinuteOfDay) return false
        if (clockEndMinuteOfDay != null && minuteOfDay > clockEndMinuteOfDay) return false
        if (recurringWeekdays.isNotEmpty()) {
            val dayOfWeek = dateTime.dayOfWeek.value % 7 // Sunday=0, Monday=1 ... Saturday=6
            if (dayOfWeek !in recurringWeekdays) return false
        }
        if (daysOfMonth.isNotEmpty() && dateTime.dayOfMonth !in daysOfMonth) return false
        return true
    }
}

enum class RecencyHint {
    NONE,
    RECENT,
    VERY_RECENT
}

enum class TemporalScope { POINT, SPAN, RECURRING }

data class TemporalModeResolution(
    val evidence: String,
    val scope: TemporalScope?,
    val modelMode: String?,
    val effectiveMode: String?
)

data class TemporalCondition(
    val evidence: String,
    val direction: Int? = null,
    val amount: Int? = null,
    val unit: String? = null,
    val mode: String? = null,
    val approximate: Boolean = false
)

object TemporalScoring {
    fun recencyScore(recordTimestamp: Long, now: Long, tauMillis: Long): Float {
        if (tauMillis <= 0L) return 0f
        val age = (now - recordTimestamp).coerceAtLeast(0L)
        return kotlin.math.exp(-age.toDouble() / tauMillis).toFloat()
    }
}
