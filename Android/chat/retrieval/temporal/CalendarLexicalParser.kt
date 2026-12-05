package com.example.chatagent.feature.chat.retrieval.temporal

/** LLM이 계산할 상대 기간과 결합할 수 있는 결정론적 달력 선택자. */
data class ExplicitCalendarDate(
    val year: Int?,
    val month: Int,
    val day: Int,
    val evidence: String
)

data class CalendarLexicalResult(
    val weekdays: Set<Int> = emptySet(),
    val daysOfMonth: Set<Int> = emptySet(),
    val explicitDates: List<ExplicitCalendarDate> = emptyList(),
    val consumedEvidence: List<String> = emptyList(),
    val remainingEvidence: List<String> = emptyList(),
    val conflict: Boolean = false
)

/**
 * 요일과 명시적 월/일은 모델 추론이 필요하지 않으므로 Temporal ML보다 먼저 소비한다.
 * 상대 기준(지난주, 2주 전, 지난달)은 원문에 남겨 기존 direction/amount/unit/mode로 해석한다.
 */
object CalendarLexicalParser {
    private val weekdays = linkedMapOf(
        "월요일" to 1, "화요일" to 2, "수요일" to 3, "목요일" to 4,
        "금요일" to 5, "토요일" to 6, "일요일" to 0
    )
    private val explicitDatePattern = Regex("(?:(\\d{4})년\\s*)?(\\d{1,2})월\\s*(\\d{1,2})일")
    private val relativeMonthDayPattern = Regex("(지난달|이번달|다음달)\\s*(\\d{1,2})일")
    private val standaloneDayPattern = Regex("^\\s*(\\d{1,2})일\\s*$")

    fun preprocess(evidence: List<String>): CalendarLexicalResult {
        val weekdayFilters = linkedSetOf<Int>()
        val monthDays = linkedSetOf<Int>()
        val explicitDates = mutableListOf<ExplicitCalendarDate>()
        val consumed = mutableListOf<String>()
        val remaining = mutableListOf<String>()
        var invalid = false

        evidence.forEach { original ->
            var residual = original.trim()
            var changed = false

            explicitDatePattern.findAll(residual).forEach { match ->
                val year = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val day = match.groupValues[3].toIntOrNull()
                if (month == null || day == null || month !in 1..12 || day !in 1..31) {
                    invalid = true
                } else {
                    explicitDates += ExplicitCalendarDate(year, month, day, match.value)
                }
                changed = true
            }
            residual = explicitDatePattern.replace(residual, " ")

            relativeMonthDayPattern.findAll(residual).forEach { match ->
                val day = match.groupValues[2].toIntOrNull()
                if (day == null || day !in 1..31) invalid = true else monthDays += day
                // `지난달 15일`에서는 15일만 소비하고 `지난달`은 LLM에 남긴다.
                residual = residual.replace(match.value, match.groupValues[1])
                changed = true
            }

            weekdays.forEach { (name, value) ->
                if (name in residual) {
                    weekdayFilters += value
                    residual = residual.replace(name, " ")
                    changed = true
                }
            }
            if ("주말" in residual) {
                weekdayFilters += setOf(0, 6)
                residual = residual.replace("주말", " ")
                changed = true
            }
            if ("평일" in residual) {
                weekdayFilters += (1..5)
                residual = residual.replace("평일", " ")
                changed = true
            }
            if ("매일" in residual) {
                weekdayFilters += (0..6)
                residual = residual.replace("매일", " ")
                changed = true
            }

            val standaloneDay = standaloneDayPattern.matchEntire(residual)?.groupValues?.get(1)?.toIntOrNull()
            if (standaloneDay != null) {
                if (standaloneDay in 1..31) monthDays += standaloneDay else invalid = true
                residual = ""
                changed = true
            }

            residual = residual
                .replace("마다", " ")
                .replace(Regex("[,.!?]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (changed) consumed += original
            if (residual.isNotBlank()) remaining += residual
        }

        val distinctDates = explicitDates.distinctBy { Triple(it.year, it.month, it.day) }
        return CalendarLexicalResult(
            weekdays = weekdayFilters,
            daysOfMonth = monthDays,
            explicitDates = distinctDates,
            consumedEvidence = consumed.distinct(),
            remainingEvidence = remaining.distinct(),
            conflict = invalid || distinctDates.size > 1
        )
    }

    fun parseWeekdays(evidence: List<String>): Set<Int> = preprocess(evidence).weekdays
}
