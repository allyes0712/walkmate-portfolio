package com.example.chatagent.feature.chat.retrieval.temporal

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 날짜/기간 condition을 모두 계산하고 교집합으로 결합한다. */
object TemporalQueryResolver {
    fun resolve(
        conditions: List<TemporalCondition>,
        lexical: TemporalLexicalResult = TemporalLexicalResult(),
        now: Long = System.currentTimeMillis()
    ): TemporalQuery {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var invalidExplicitDate = false
        val explicitDateRanges = lexical.explicitDates.mapNotNull { explicit ->
            runCatching {
                val date = LocalDate.of(explicit.year ?: today.year, explicit.month, explicit.day)
                dayRange(date, 0, zone)
            }.getOrElse {
                invalidExplicitDate = true
                null
            }
        }
        val modeResolutions = conditions.map { condition ->
            val scope = when (condition.evidence.trim()) {
                in lexical.remainingDateEvidence -> lexical.dateScope
                in lexical.remainingTimeEvidence -> lexical.timeScope
                else -> null
            }
            TemporalModeResolution(
                evidence = condition.evidence,
                scope = scope,
                modelMode = condition.mode,
                effectiveMode = effectiveMode(condition, scope)
            )
        }
        val ranges = conditions.zip(modeResolutions).mapNotNull { (condition, resolution) ->
            resolveCondition(condition, now, resolution.effectiveMode)
        } + explicitDateRanges + lexical.relativeDayOffsets.map { dayRange(today, it, zone) }
        val intersection = intersect(ranges)
        val conflict = lexical.conflict || invalidExplicitDate || intersection?.second == true
        val range = intersection?.first
        val clock = lexical.explicitClock
        val hourRange = if (clock == null) lexical.dayPart?.hourRange else null
        val clockStart = clock?.minuteOfDay
        val clockEnd = clock?.let { if (it.hasExplicitMinute) it.minuteOfDay else it.minuteOfDay + 59 }
        // 날짜 쪽의 모호한 과거 표현(예: "최근 기록", "며칠 전")은
        // 정확한 timestamp 범위를 만들 수 없지만, 최신 후보를 우선 검색하라는
        // soft recency 신호로는 사용할 수 있다. lexical의 명시적 recency가
        // 있으면 더 강한 VERY_RECENT/RECENT 값을 유지한다.
        val conditionRecency = conditions
            .asSequence()
            .filter { condition ->
                condition.direction == -1 &&
                    condition.amount == null &&
                    // 일부 Temporal 모델은 모호한 "최근"에 mode를 생략한다.
                    // amount가 없으므로 calendar hard range로 계산할 수 없고,
                    // mode가 null이어도 동일한 soft hint로 취급한다.
                    (condition.mode == null || condition.mode in setOf("offset", "window"))
            }
            .map { RecencyHint.RECENT }
            .firstOrNull() ?: RecencyHint.NONE
        val recencyHint = when {
            lexical.recencyHint == RecencyHint.VERY_RECENT -> RecencyHint.VERY_RECENT
            lexical.recencyHint == RecencyHint.RECENT || conditionRecency == RecencyHint.RECENT -> RecencyHint.RECENT
            else -> RecencyHint.NONE
        }
        return TemporalQuery(
            hardStartTimestamp = range?.first,
            hardEndTimestamp = range?.second,
            hourRange = hourRange,
            clockStartMinuteOfDay = clockStart,
            clockEndMinuteOfDay = clockEnd,
            recencyHint = recencyHint,
            dateScope = lexical.dateScope,
            timeScope = lexical.timeScope,
            recurringWeekdays = lexical.recurringWeekdays,
            daysOfMonth = lexical.daysOfMonth,
            modeResolutions = modeResolutions,
            conflict = conflict
        )
    }

    /** QExtractor scope controls range shape; the Temporal model supplies direction/amount/unit. */
    private fun effectiveMode(condition: TemporalCondition, scope: TemporalScope?): String? {
        val unit = condition.unit
        return when {
            scope == TemporalScope.POINT && condition.mode == "window" ->
                if (unit in setOf("day", "week", "month", "year")) "calendar" else "offset"
            scope == TemporalScope.POINT && condition.mode == null &&
                unit in setOf("day", "week", "month", "year") -> "calendar"
            scope == TemporalScope.SPAN && condition.amount != null && condition.amount > 0 &&
                unit in setOf("minute", "hour", "day", "week", "month", "year") -> "window"
            else -> condition.mode
        }
    }

    private fun resolveCondition(
        condition: TemporalCondition,
        now: Long,
        effectiveMode: String?
    ): Pair<Long, Long>? {
        val direction = condition.direction ?: -1
        // 소형 Temporal 모델이 `이번주/이번달/오늘`의 direction=0은 맞게 내면서
        // amount를 null로 두는 경우가 있다. calendar는 방향 자체가 선택할 달력
        // 기간을 확정하므로 현재=0, 이전/다음=1로 안전하게 복구할 수 있다.
        val amount = condition.amount ?: when {
            effectiveMode == "calendar" && direction == 0 -> 0
            effectiveMode == "calendar" && direction in setOf(-1, 1) -> 1
            else -> return null
        }
        val unit = condition.unit ?: return null
        val approximate = condition.approximate
        // 모델이 "사흘 전" 같은 정확한 일수 표현을 colloquial하다는 이유로
        // approximate=true로 표시해도, 명시적인 날짜 offset은 버리지 않는다.
        if (approximate && condition.mode != "calendar") return null
        return when (effectiveMode) {
            "window" -> windowRange(now, direction, amount, unit)
            "calendar" -> calendarRange(now, direction, amount, unit)
            "offset" -> offsetRange(now, direction, amount, unit, approximate)
            else -> offsetRange(now, direction, amount, unit, approximate)
        }
    }

    private fun calendarRange(now: Long, direction: Int, amount: Int, unit: String): Pair<Long, Long>? {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (unit) {
            "day" -> dayRange(today, direction * amount, zone)
            "week" -> weekRange(today, direction * amount, zone)
            "month" -> monthRange(today, direction * amount, zone)
            "year" -> yearRange(today, direction * amount, zone)
            else -> null
        }
    }

    private fun offsetRange(now: Long, direction: Int, amount: Int, unit: String, approximate: Boolean): Pair<Long, Long>? {
        if (approximate) return null
        val duration = durationFor(amount, unit)
        return if (duration != null && unit in setOf("minute", "hour")) {
            val point = now + direction * duration
            point - 60_000L to point + 60_000L
        } else {
            val zone = ZoneId.systemDefault()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            when (unit) {
                "day" -> dayRange(today, direction * amount, zone)
                "week" -> weekRange(today, direction * amount, zone)
                "month" -> monthRange(today, direction * amount, zone)
                else -> null
            }
        }
    }

    /**
     * minute/hour window는 실제 경과시간을 사용한다. 반면 day/week window는
     * `지난 4일간`의 시작 날짜 오전 기록이 현재 시각 때문에 빠지지 않도록
     * N일 전 00:00부터 현재 시각까지의 범위로 계산한다.
     */
    private fun windowRange(now: Long, direction: Int, amount: Int, unit: String): Pair<Long, Long>? {
        if (amount <= 0) return null
        val duration = durationFor(amount, unit)
        if (unit in setOf("minute", "hour")) {
            duration ?: return null
            return if (direction > 0) now to now + duration else now - duration to now
        }
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val boundary = when (unit) {
            "day" -> today.plusDays(direction * amount.toLong())
            "week" -> today.plusWeeks(direction * amount.toLong())
            "month" -> today.plusMonths(direction * amount.toLong())
            "year" -> today.plusYears(direction * amount.toLong())
            else -> return null
        }.atStartOfDay(zone).toInstant().toEpochMilli()
        return if (direction > 0) {
            now to boundary
        } else {
            boundary to now
        }
    }

    private fun durationFor(amount: Int, unit: String): Long? = when (unit) {
        "minute" -> amount * 60_000L
        "hour" -> amount * 3_600_000L
        "day" -> amount * 86_400_000L
        "week" -> amount * 7L * 86_400_000L
        else -> null
    }

    private fun dayRange(date: LocalDate, offset: Int, zone: ZoneId): Pair<Long, Long> {
        val start = date.plusDays(offset.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(offset.toLong() + 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    private fun weekRange(date: LocalDate, offset: Int, zone: ZoneId): Pair<Long, Long> {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(offset.toLong())
        val start = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = monday.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    private fun monthRange(date: LocalDate, offset: Int, zone: ZoneId): Pair<Long, Long> {
        val first = date.withDayOfMonth(1).plusMonths(offset.toLong())
        val start = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = first.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    private fun yearRange(date: LocalDate, offset: Int, zone: ZoneId): Pair<Long, Long> {
        val first = date.withDayOfYear(1).plusYears(offset.toLong())
        val start = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = first.plusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    private fun intersect(ranges: List<Pair<Long, Long>>): Pair<Pair<Long, Long>, Boolean>? {
        if (ranges.isEmpty()) return null
        val start = ranges.maxOf { it.first }
        val end = ranges.minOf { it.second }
        return (start to end) to (start >= end)
    }
}
