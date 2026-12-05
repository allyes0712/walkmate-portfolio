package com.example.chatagent.feature.chat.retrieval.temporal

enum class DayPart { DAWN, MORNING, NOON, AFTERNOON, EVENING, NIGHT }

data class ExplicitClockTime(
    val hour: Int,
    val minute: Int,
    val hasExplicitMinute: Boolean
) { val minuteOfDay: Int get() = hour * 60 + minute }

data class DayPartLexicalResult(
    val dayPart: DayPart,
    val hourRange: IntRange,
    val consumedEvidence: List<String>
)

data class TemporalLexicalResult(
    val dayPart: DayPartLexicalResult? = null,
    val explicitClock: ExplicitClockTime? = null,
    val recencyHint: RecencyHint = RecencyHint.NONE,
    val consumedTimeEvidence: List<String> = emptyList(),
    val remainingTimeEvidence: List<String> = emptyList(),
    val consumedDateEvidence: List<String> = emptyList(),
    val remainingDateEvidence: List<String> = emptyList(),
    val dateScope: TemporalScope? = null,
    val timeScope: TemporalScope? = null,
    val recurringWeekdays: Set<Int> = emptySet(),
    val daysOfMonth: Set<Int> = emptySet(),
    val explicitDates: List<ExplicitCalendarDate> = emptyList(),
    val relativeDayOffsets: Set<Int> = emptySet(),
    val conflict: Boolean = false
)

/** 명확한 시간대/시각/최근성 표현을 모델 호출 전에 deterministic 처리한다. */
object DayPartLexicalResolver {
    private val aliases = linkedMapOf(
        "이른 아침" to DayPart.MORNING, "늦은 아침" to DayPart.MORNING,
        "저녁때" to DayPart.EVENING, "늦은 저녁" to DayPart.EVENING,
        "늦은 밤" to DayPart.NIGHT, "밤늦게" to DayPart.NIGHT,
        "점심때" to DayPart.NOON, "새벽" to DayPart.DAWN,
        "오전" to DayPart.MORNING, "아침" to DayPart.MORNING,
        "낮" to DayPart.AFTERNOON, "한낮" to DayPart.NOON, "점심" to DayPart.NOON,
        "오후" to DayPart.AFTERNOON, "저녁" to DayPart.EVENING, "밤" to DayPart.NIGHT
    )
    private val ranges = mapOf(
        DayPart.DAWN to (0..5), DayPart.MORNING to (5..11), DayPart.NOON to (11..14),
        DayPart.AFTERNOON to (12..18), DayPart.EVENING to (17..23), DayPart.NIGHT to (20..23)
    )
    private val orderedAliases = aliases.keys.sortedByDescending { it.length }

    fun preprocess(evidence: TemporalEvidence): TemporalLexicalResult {
        val calendar = CalendarLexicalParser.preprocess(evidence.dateEvidence)
        val clockMatches = evidence.timeEvidence.mapNotNull { ExplicitClockParser.parse(it) }
        val explicitClock = clockMatches.firstOrNull()
        val clockConflict = clockMatches.map { it.minuteOfDay }.distinct().size > 1
        val clockEvidence = evidence.timeEvidence.filter { ExplicitClockParser.parse(it) != null }
        // Minimal extractor가 "오전"과 "오전 3시"를 모두 반환할 수 있으므로,
        // 명시 시각에 포함된 meridiem은 별도 daypart evidence로 다시 보내지 않는다.
        val clockMeridiemEvidence = if (explicitClock != null) {
            evidence.timeEvidence.filter { candidate ->
                candidate !in clockEvidence && clockEvidence.any { clock ->
                    orderedAliases.any { alias -> alias == candidate && clock.contains(alias) }
                }
            }
        } else emptyList()
        val remainingAfterClock = evidence.timeEvidence.filterNot {
            it in clockEvidence || it in clockMeridiemEvidence
        }
        val dayPartMatches = remainingAfterClock.mapNotNull { original ->
                val alias = orderedAliases.firstOrNull { original.normalize().contains(it) } ?: return@mapNotNull null
                val part = aliases.getValue(alias)
                DayPartLexicalResult(part, ranges.getValue(part), listOf(original))
            }
        val dayPart = if (explicitClock == null) dayPartMatches.firstOrNull() else null
        val dayPartEvidence = dayPart?.consumedEvidence.orEmpty()
        val recencyEvidence = remainingAfterClock.filter { RecencyParser.parse(it) != RecencyHint.NONE }
        val dateRecencyEvidence = calendar.remainingEvidence.filter {
            RecencyParser.parseDate(it) != RecencyHint.NONE
        }
        val relativeDays = mapOf("오늘" to 0, "어제" to -1, "그저께" to -2)
        val relativeDayEvidence = calendar.remainingEvidence.filter { it.trim() in relativeDays }
        val recency = (recencyEvidence.map { RecencyParser.parse(it) } +
            dateRecencyEvidence.map { RecencyParser.parseDate(it) })
            .maxByOrNull { if (it == RecencyHint.VERY_RECENT) 2 else 1 } ?: RecencyHint.NONE
        val consumed = (clockEvidence + clockMeridiemEvidence + dayPartEvidence + recencyEvidence).distinct()
        return TemporalLexicalResult(
            dayPart = dayPart, explicitClock = explicitClock, recencyHint = recency,
            consumedTimeEvidence = consumed,
            remainingTimeEvidence = evidence.timeEvidence.filterNot { it in consumed },
            consumedDateEvidence = (calendar.consumedEvidence + dateRecencyEvidence + relativeDayEvidence).distinct(),
            remainingDateEvidence = calendar.remainingEvidence.filterNot { it in dateRecencyEvidence || it in relativeDayEvidence },
            dateScope = evidence.dateScope,
            timeScope = evidence.timeScope,
            recurringWeekdays = calendar.weekdays,
            daysOfMonth = calendar.daysOfMonth,
            explicitDates = calendar.explicitDates,
            relativeDayOffsets = relativeDayEvidence.mapNotNull { relativeDays[it.trim()] }.toSet(),
            conflict = calendar.conflict || relativeDayEvidence.map { relativeDays[it.trim()] }.distinct().size > 1 || clockConflict ||
                (explicitClock == null && dayPartMatches.map { it.dayPart }.distinct().size > 1)
        )
    }

    fun resolve(evidence: List<String>): DayPartLexicalResult? =
        preprocess(TemporalEvidence(timeEvidence = evidence)).dayPart

    private fun String.normalize(): String = trim().replace(Regex("\\s+"), " ")
}

object ExplicitClockParser {
    // `시간` is a duration unit; it must not be consumed as a `시` clock suffix.
    private val pattern = Regex("(?<!\\d)(?:(오전|오후)\\s*)?(\\d{1,2})시(?!\\s*간)(?:\\s*(반|\\d{1,2}분))?")
    fun parse(text: String): ExplicitClockTime? {
        val match = pattern.find(text) ?: return null
        val meridiem = match.groupValues[1]
        var hour = match.groupValues[2].toIntOrNull() ?: return null
        val minuteToken = match.groupValues[3]
        val hasMinute = minuteToken.isNotBlank()
        val minute = when {
            minuteToken == "반" -> 30
            minuteToken.endsWith("분") -> minuteToken.removeSuffix("분").toIntOrNull() ?: return null
            else -> 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        if (meridiem == "오전" && hour == 12) hour = 0
        if (meridiem == "오후" && hour in 1..11) hour += 12
        return ExplicitClockTime(hour, minute, hasMinute)
    }
}

object RecencyParser {
    /** A bare "최근" is a soft hint, unlike a quantified period such as "최근 일주일". */
    fun parseDate(text: String): RecencyHint =
        if (text.trim() in setOf("최근", "최근에")) RecencyHint.RECENT else RecencyHint.NONE

    fun parse(text: String): RecencyHint = when {
        "방금" in text -> RecencyHint.VERY_RECENT
        listOf("아까", "좀 전에", "조금 전").any(text::contains) -> RecencyHint.RECENT
        else -> RecencyHint.NONE
    }
}

object RecurringTemporalParser {
    fun parse(evidence: List<String>): Set<Int> = CalendarLexicalParser.parseWeekdays(evidence)
}
