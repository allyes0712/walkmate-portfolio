package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.DayPart
import com.example.chatagent.feature.chat.retrieval.temporal.DayPartLexicalResolver
import com.example.chatagent.feature.chat.retrieval.temporal.ExplicitClockParser
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint
import com.example.chatagent.feature.chat.retrieval.temporal.RecurringTemporalParser
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalCondition
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalInterpretation
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalInterpretationParser
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalScope
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporalProcessingTest {
    @Test
    fun queryExtractorParsesRequestOutputsAndAggregations() {
        val query = QueryExtractor.parse(
            """
            {
              "request": {
                "type": "aggregate",
                "evidence": "총 산책 거리와 시간",
                "outputs": ["distance", "duration"],
                "aggregations": [
                  {"operator":"sum","field":"distance","limit":null},
                  {"operator":"sum","field":"duration","limit":null}
                ]
              },
              "date":{"evidence":["이번 달"],"scope":"point"},
              "time":{"evidence":[],"scope":null},
              "activity":{"evidence":["산책"]},
              "location":{"evidence":[]},
              "media":{"evidence":[]},
              "weather":{"evidence":[]},
              "route":{"evidence":[]},
              "mood":{"evidence":[]}
            }
            """.trimIndent()
        )

        assertEquals("aggregate", query?.request?.type)
        assertEquals(listOf("DISTANCE", "DURATION"), query?.request?.outputs)
        assertEquals(listOf("DISTANCE", "DURATION"), query?.request?.aggregations?.map { it.field })
        assertEquals(listOf("이번 달"), query?.dateEvidence)
    }

    @Test
    fun queryExtractorAcceptsSingleEvidenceStringWithoutSearchTerms() {
        val query = QueryExtractor.parse(
            """
            {
              "request":{"type":"exists","evidence":"적 있어","outputs":[],"aggregations":[]},
              "date":{"evidence":"흐린 날","scope":"point"},
              "time":{"evidence":[],"scope":null},
              "activity":{"evidence":["산책한"]},
              "location":{"evidence":[]},
              "media":{"evidence":[]},
              "weather":{"evidence":"흐린 날"},
              "route":{"evidence":[]},
              "mood":{"evidence":[]}
            }
            """.trimIndent()
        )

        assertEquals(listOf("흐린 날"), query?.dateEvidence)
        assertEquals(
            listOf("ACTIVITY", "WEATHER"),
            query?.conditions?.map { it.field }
        )
    }

    @Test
    fun temporalParserReadsConditionsAndPreservesSemanticClassification() {
        val parsed = TemporalInterpretationParser.parse(
            """
            {
              "conditions": [
                {"evidence":"어제","is_temporal":true,"direction":-1,"amount":1,"unit":"day","mode":"calendar","approximate":false},
                {"evidence":"야시장 간 날","is_temporal":false,"direction":null,"amount":null,"unit":null,"mode":null,"approximate":false}
              ]
            }
            """.trimIndent()
        )

        assertEquals(listOf("어제"), parsed.conditions.map { it.evidence })
        assertEquals(listOf(true, false), parsed.classifications.map { it.isTemporal })
        assertEquals(listOf("어제", "야시장 간 날"), parsed.classifications.map { it.evidence })
        assertTrue(parsed.semanticEvidence.isEmpty())
    }

    @Test
    fun temporalParserAcceptsNumericIsTemporalForDiagnosticCompatibility() {
        val parsed = TemporalInterpretationParser.parse(
            """
            {"conditions":[
              {"evidence":"3일 전","is_temporal":1,"direction":-1,"amount":3,"unit":"day","mode":"offset","approximate":false},
              {"evidence":"비 오던 날","is_temporal":0,"direction":null,"amount":null,"unit":null,"mode":null,"approximate":false}
            ]}
            """.trimIndent()
        )

        assertEquals(listOf("3일 전"), parsed.conditions.map { it.evidence })
        assertEquals(listOf(true, false), parsed.classifications.map { it.isTemporal })
    }

    @Test
    fun temporalParserPreservesSemanticEvidenceBesideTemporalConditions() {
        val parsed = TemporalInterpretationParser.parse(
            """
            {
              "temporal_conditions": [
                {"evidence":"어제","direction":-1,"amount":1,"unit":"day","mode":"calendar","approximate":false}
              ],
              "semantic_evidence": ["야시장 간 날"]
            }
            """.trimIndent()
        )

        assertEquals(listOf("어제"), parsed.conditions.map { it.evidence })
        assertEquals(listOf("야시장 간 날"), parsed.semanticEvidence)
    }

    @Test
    fun temporalParserRecoversLegacyAllNullConditionAsSemanticEvidence() {
        val parsed = TemporalInterpretationParser.parse(
            """
            {
              "temporal_conditions": [
                {"evidence":"야시장간날","direction":null,"amount":null,"unit":null,"mode":null,"approximate":true}
              ]
            }
            """.trimIndent()
        )

        assertTrue(parsed.conditions.isEmpty())
        assertEquals(listOf("야시장간날"), parsed.semanticEvidence)
    }

    @Test
    fun qExtractorScopeIsPreserved() {
        val query = QueryExtractor.parse(
            """
            {"date":{"evidence":["최근 3일 동안"],"scope":"span"},"time":{"evidence":["아침마다"],"scope":"recurring"}}
            """.trimIndent()
        )
        assertEquals(TemporalScope.SPAN, query?.dateScope)
        assertEquals(TemporalScope.RECURRING, query?.timeScope)
    }

    @Test
    fun recurringWeekdaysAreResolvedWithoutLocale() {
        assertEquals(setOf(0, 6), RecurringTemporalParser.parse(listOf("주말마다")))
        assertEquals(setOf(1, 2, 3, 4, 5), RecurringTemporalParser.parse(listOf("평일마다")))
        assertEquals(setOf(1), RecurringTemporalParser.parse(listOf("월요일마다")))
        assertEquals(setOf(2), RecurringTemporalParser.parse(listOf("2주 전 화요일")))
    }

    @Test
    fun weekdayIsConsumedBeforeTemporalLlmAndCombinedWithWeekRange() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("2주 전 화요일"), dateScope = TemporalScope.POINT)
        )

        assertEquals(setOf(2), lexical.recurringWeekdays)
        assertEquals(listOf("2주 전"), lexical.remainingDateEvidence)

        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("2주 전", -1, 2, "week", "offset")),
            lexical,
            now
        )
        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(resolved.hardEndTimestamp!!).atZone(zone)
        assertEquals(LocalDate.of(2026, 8, 31), start.toLocalDate())
        assertEquals(LocalDate.of(2026, 9, 7), end.toLocalDate())
        assertTrue(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 1, 10, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 2, 10, 0, 0, 0, zone).toInstant().toEpochMilli()))
    }

    @Test
    fun pointScopeOverridesWindowModeForLastWeekTuesday() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 22, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("지난주 화요일"), dateScope = TemporalScope.POINT)
        )

        assertEquals(listOf("지난주"), lexical.remainingDateEvidence)
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("지난주", -1, 1, "week", "window")), lexical, now
        )

        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!).atZone(zone).toLocalDate()
        val end = java.time.Instant.ofEpochMilli(resolved.hardEndTimestamp!!).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 9, 14), start)
        assertEquals(LocalDate.of(2026, 9, 21), end)
        assertTrue(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 15, 19, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 22, 10, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertEquals("calendar", resolved.modeResolutions.single().effectiveMode)
    }

    @Test
    fun spanScopeOverridesPointModeButAbsentScopeKeepsModelMode() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 22, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val condition = TemporalCondition("최근 일주일", -1, 1, "week", "calendar")
        val span = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("최근 일주일"), dateScope = TemporalScope.SPAN)
        )

        val spanResolved = TemporalQueryResolver.resolve(listOf(condition), span, now)
        assertEquals(LocalDate.of(2026, 9, 15), java.time.Instant.ofEpochMilli(spanResolved.hardStartTimestamp!!).atZone(zone).toLocalDate())
        assertEquals(now, spanResolved.hardEndTimestamp)
        assertEquals("window", spanResolved.modeResolutions.single().effectiveMode)

        val modelOnly = TemporalQueryResolver.resolve(listOf(condition), now = now)
        assertEquals(LocalDate.of(2026, 9, 14), java.time.Instant.ofEpochMilli(modelOnly.hardStartTimestamp!!).atZone(zone).toLocalDate())
        assertEquals("calendar", modelOnly.modeResolutions.single().effectiveMode)
    }

    @Test
    fun datePointScopeDoesNotOverrideTimeConditionMode() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 22, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(
                dateEvidence = listOf("지난주"),
                dateScope = TemporalScope.POINT,
                timeEvidence = listOf("지난 3시간"),
                timeScope = TemporalScope.SPAN
            )
        )
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("지난 3시간", -1, 3, "hour", "window")), lexical, now
        )

        assertEquals("window", resolved.modeResolutions.single().effectiveMode)
        assertEquals(now - 3 * 60 * 60_000L, resolved.hardStartTimestamp)
        assertEquals(now, resolved.hardEndTimestamp)
    }

    @Test
    fun spanScopeSupportsMonthWindowAndVagueRecentStaysSoft() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 22, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val monthLexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("최근 한 달"), dateScope = TemporalScope.SPAN)
        )
        val month = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("최근 한 달", -1, 1, "month", "offset")), monthLexical, now
        )
        assertEquals(LocalDate.of(2026, 8, 22), java.time.Instant.ofEpochMilli(month.hardStartTimestamp!!).atZone(zone).toLocalDate())
        assertEquals(now, month.hardEndTimestamp)

        val recentLexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("최근"), dateScope = TemporalScope.POINT)
        )
        val recent = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("최근", -1, null, null, "window", approximate = true)), recentLexical, now
        )
        assertEquals(null, recent.hardStartTimestamp)
        assertEquals(RecencyHint.RECENT, recent.recencyHint)
    }

    @Test
    fun currentWeekCalendarRecoversMissingZeroAmountBeforeWeekdaySql() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("이번주 화요일"), dateScope = TemporalScope.POINT)
        )
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("이번주", direction = 0, amount = null, unit = "week", mode = "calendar")),
            lexical,
            now
        )

        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!).atZone(zone).toLocalDate()
        val end = java.time.Instant.ofEpochMilli(resolved.hardEndTimestamp!!).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 9, 14), start)
        assertEquals(LocalDate.of(2026, 9, 21), end)
        assertTrue(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 15, 9, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 8, 9, 0, 0, 0, zone).toInstant().toEpochMilli()))
    }

    @Test
    fun relativeMonthDayNarrowsCalendarMonth() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("지난달 15일"), dateScope = TemporalScope.POINT)
        )

        assertEquals(setOf(15), lexical.daysOfMonth)
        assertEquals(listOf("지난달"), lexical.remainingDateEvidence)

        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("지난달", -1, 1, "month", "calendar")),
            lexical,
            now
        )
        assertTrue(resolved.matchesTimestamp(ZonedDateTime.of(2026, 8, 15, 18, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 8, 16, 18, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 15, 18, 0, 0, 0, zone).toInstant().toEpochMilli()))
    }

    @Test
    fun explicitMonthDayBecomesCurrentYearDayRange() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 20, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("9월 5일"), dateScope = TemporalScope.POINT)
        )
        val resolved = TemporalQueryResolver.resolve(emptyList(), lexical, now)

        assertTrue(lexical.remainingDateEvidence.isEmpty())
        assertTrue(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 5, 19, 0, 0, 0, zone).toInstant().toEpochMilli()))
        assertFalse(resolved.matchesTimestamp(ZonedDateTime.of(2026, 9, 6, 0, 0, 0, 0, zone).toInstant().toEpochMilli()))
    }

    @Test
    fun minimalExtractorKeepsKoreanNumberWeekAndWeekdayTogether() {
        val evidence = MinimalTemporalExtractor.extract("이주 전 화요일 산책")
        assertTrue(evidence.dateEvidence.any { it.contains("이주 전") && it.contains("화요일") })
    }

    @Test
    fun qExtractorEvidenceResolvesYesterdayAndDaytimeWithoutMinimalExtractor() {
        val evidence = TemporalEvidence(
            dateEvidence = listOf("어제"),
            timeEvidence = listOf("낮에")
        )
        val lexical = DayPartLexicalResolver.preprocess(evidence)
        assertEquals(DayPart.AFTERNOON, lexical.dayPart?.dayPart)
        assertEquals(12..18, lexical.dayPart?.hourRange)
    }

    @Test
    fun todayIsResolvedToLocalCalendarDayWithoutTemporalModel() {
        val zone = java.time.ZoneId.systemDefault()
        val now = java.time.LocalDate.of(2026, 10, 4).atTime(15, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("오늘"))
        )
        assertTrue(lexical.remainingDateEvidence.isEmpty())
        val resolved = TemporalQueryResolver.resolve(emptyList(), lexical, now)
        val start = java.time.LocalDate.of(2026, 10, 4).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = java.time.LocalDate.of(2026, 10, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        assertEquals(start, resolved.hardStartTimestamp)
        assertEquals(end, resolved.hardEndTimestamp)
    }

    @Test
    fun daypartIsConsumedBeforeResolver() {
        val result = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("어제"), timeEvidence = listOf("저녁"))
        )
        assertEquals(DayPart.EVENING, result.dayPart?.dayPart)
        assertEquals(17..23, result.dayPart?.hourRange)
        assertTrue(result.remainingTimeEvidence.isEmpty())
    }

    @Test
    fun hourDurationsAreNotPartiallyConsumedAsClockTimes() {
        listOf("13시간 전", "13시간 후", "13시간 동안", "3시간 30분 전", "13시 간 전").forEach { evidence ->
            assertEquals(evidence, null, ExplicitClockParser.parse(evidence))
            val lexical = DayPartLexicalResolver.preprocess(TemporalEvidence(timeEvidence = listOf(evidence)))
            assertEquals(evidence, null, lexical.explicitClock)
            assertEquals(evidence, listOf(evidence), lexical.remainingTimeEvidence)
            val resolved = TemporalQueryResolver.resolve(emptyList(), lexical)
            assertEquals(evidence, null, resolved.clockStartMinuteOfDay)
            assertEquals(evidence, null, resolved.clockEndMinuteOfDay)
        }
    }

    @Test
    fun minimalExtractorDoesNotInventClockEvidenceInsideHourDuration() {
        val evidence = MinimalTemporalExtractor.extract("13시간 전 산책했어")
        assertTrue(evidence.timeEvidence.isEmpty())
        val mixed = MinimalTemporalExtractor.extract("13시간 전 말고 오후 3시 반에 산책했어")
        assertTrue(mixed.timeEvidence.contains("오후 3시 반"))
        assertFalse(mixed.timeEvidence.contains("13시"))
        assertEquals(null, ExplicitClockParser.parse("113시"))
        assertEquals(13, ExplicitClockParser.parse("13시")?.hour)
        assertEquals(15, ExplicitClockParser.parse("오후 3시 반")?.hour)
        assertEquals(30, ExplicitClockParser.parse("오후 3시 반")?.minute)
    }

    @Test
    fun explicitClockTakesPriorityOverDaypart() {
        val result = DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("오전 3시"))
        )
        assertEquals(3, result.explicitClock?.hour)
        assertEquals(0, result.explicitClock?.minute)
        assertEquals(null, result.dayPart)
        assertTrue(result.remainingTimeEvidence.isEmpty())
    }

    @Test
    fun parsesHalfHourAndAfternoon() {
        val result = DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("오후 3시 반"))
        )
        assertEquals(15, result.explicitClock?.hour)
        assertEquals(30, result.explicitClock?.minute)
    }

    @Test
    fun combinesYesterdayWithExplicitClockWithoutDaypart() {
        val now = ZonedDateTime.of(2026, 9, 9, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(dateEvidence = listOf("어제"), timeEvidence = listOf("오전 3시"))
        )
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("어제", direction = -1, amount = 1, unit = "day", mode = "calendar")),
            lexical = lexical,
            now = now
        )
        assertEquals(null, resolved.hourRange)
        assertEquals(180, resolved.clockStartMinuteOfDay)
        assertEquals(239, resolved.clockEndMinuteOfDay)
        assertFalse(resolved.conflict)
    }

    @Test
    fun explicitClockConsumesMeridiemDuplicateFromExtractor() {
        val lexical = DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("오전", "오전 3시"))
        )
        assertEquals(3, lexical.explicitClock?.hour)
        assertEquals(null, lexical.dayPart)
        assertTrue(lexical.remainingTimeEvidence.isEmpty())
    }

    @Test
    fun minimalExtractorKeepsResolverEvidenceVerbatim() {
        val evidence = MinimalTemporalExtractor.extract("최근 일주일 저녁, 3일쯤 전부터 몇시간 전까지")
        assertTrue(evidence.dateEvidence.any { it.contains("최근") })
        assertTrue(evidence.dateEvidence.any { it.contains("3일") })
        assertTrue(evidence.timeEvidence.any { it.contains("저녁") })
        assertTrue(evidence.timeEvidence.any { it.contains("몇시간") })
    }

    @Test
    fun bareRecentIsSoftHintWithoutHardTimestampRange() {
        val evidence = MinimalTemporalExtractor.extract("최근 들은 음악을 알려줘")
        assertEquals(listOf("최근"), evidence.dateEvidence)

        val lexical = DayPartLexicalResolver.preprocess(evidence)
        assertEquals(RecencyHint.RECENT, lexical.recencyHint)
        assertEquals(listOf("최근"), lexical.consumedDateEvidence)
        assertTrue(lexical.remainingDateEvidence.isEmpty())

        val resolved = TemporalQueryResolver.resolve(emptyList(), lexical, now = 1_725_000_000_000L)
        assertEquals(RecencyHint.RECENT, resolved.recencyHint)
        assertEquals(null, resolved.hardStartTimestamp)
        assertEquals(null, resolved.hardEndTimestamp)
    }

    @Test
    fun quantifiedRecentPeriodRemainsForTemporalResolver() {
        val evidence = MinimalTemporalExtractor.extract("최근 일주일 기록")
        assertEquals(listOf("최근 일주일"), evidence.dateEvidence)

        val lexical = DayPartLexicalResolver.preprocess(evidence)
        assertEquals(RecencyHint.NONE, lexical.recencyHint)
        assertEquals(listOf("최근 일주일"), lexical.remainingDateEvidence)
        assertTrue(MinimalTemporalExtractor.extract("최근 3일 기록").dateEvidence.isEmpty())
    }

    @Test
    fun parsesRemainingDaypartsAndClockForms() {
        assertEquals(DayPart.DAWN, DayPartLexicalResolver.resolve(listOf("새벽"))?.dayPart)
        assertEquals(DayPart.MORNING, DayPartLexicalResolver.resolve(listOf("오늘 아침"))?.dayPart)
        assertEquals(12..18, DayPartLexicalResolver.resolve(listOf("낮"))?.hourRange)
        assertEquals(DayPart.NOON, DayPartLexicalResolver.resolve(listOf("점심때"))?.dayPart)
        assertEquals(DayPart.NIGHT, DayPartLexicalResolver.resolve(listOf("지난주 밤"))?.dayPart)
        assertEquals(14, com.example.chatagent.feature.chat.retrieval.temporal.ExplicitClockParser.parse("14시")?.hour)
        assertEquals(15, com.example.chatagent.feature.chat.retrieval.temporal.ExplicitClockParser.parse("오후 3시")?.hour)
    }

    @Test
    fun recencyIsHintNotHardRange() {
        val result = DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("방금"))
        )
        assertEquals(RecencyHint.VERY_RECENT, result.recencyHint)
        assertTrue(result.remainingTimeEvidence.isEmpty())
        val resolved = TemporalQueryResolver.resolve(emptyList(), result, now = 1_725_000_000_000L)
        assertEquals(null, resolved.hardStartTimestamp)
        assertEquals(RecencyHint.VERY_RECENT, resolved.recencyHint)
    }

    @Test
    fun recencyAliasesRemainSoftHints() {
        assertEquals(RecencyHint.RECENT, DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("아까"))
        ).recencyHint)
        assertEquals(RecencyHint.RECENT, DayPartLexicalResolver.preprocess(
            TemporalEvidence(timeEvidence = listOf("좀 전에"))
        ).recencyHint)
    }

    @Test
    fun vaguePastDateConditionBecomesRecentHintWithoutHardRange() {
        val resolved = TemporalQueryResolver.resolve(
            listOf(
                TemporalCondition(
                    evidence = "최근 기록",
                    direction = -1,
                    amount = null,
                    unit = null,
                    mode = "offset",
                    approximate = true
                )
            ),
            now = 1_725_000_000_000L
        )
        assertEquals(RecencyHint.RECENT, resolved.recencyHint)
        assertTrue(resolved.recencyRequested)
        assertEquals(null, resolved.hardStartTimestamp)
        assertEquals(null, resolved.hardEndTimestamp)
    }

    @Test
    fun intersectsYesterdayAndEvening() {
        val now = ZonedDateTime.of(2026, 9, 9, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val lexical = DayPartLexicalResolver.preprocess(TemporalEvidence(timeEvidence = listOf("저녁")))
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("어제", -1, 1, "day", "calendar")),
            lexical,
            now
        )
        assertFalse(resolved.conflict)
        assertEquals(17..23, resolved.hourRange)
        assertTrue(resolved.hardStartTimestamp!! < resolved.hardEndTimestamp!!)
    }

    @Test
    fun combinesRecentWeekWithEveningAndOffsetNight() {
        val now = ZonedDateTime.of(2026, 9, 9, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val evening = DayPartLexicalResolver.preprocess(TemporalEvidence(timeEvidence = listOf("저녁")))
        val recentWeek = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("최근 일주일", amount = 1, unit = "week", mode = "window")),
            lexical = evening,
            now = now
        )
        assertFalse(recentWeek.conflict)
        assertEquals(17..23, recentWeek.hourRange)

        val night = DayPartLexicalResolver.preprocess(TemporalEvidence(timeEvidence = listOf("밤")))
        val threeDaysAgo = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("3일 전", direction = -1, amount = 3, unit = "day", mode = "offset")),
            lexical = night,
            now = now
        )
        assertFalse(threeDaysAgo.conflict)
        assertEquals(20..23, threeDaysAgo.hourRange)
    }

    @Test
    fun dayWindowUsesCalendarBoundariesInsteadOfCurrentClockTime() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.of(2026, 9, 14, 20, 37, 0, 0, zone).toInstant().toEpochMilli()
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("지난 4일간", direction = -1, amount = 4, unit = "day", mode = "window")),
            now = now
        )

        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!).atZone(zone)
        val end = java.time.Instant.ofEpochMilli(resolved.hardEndTimestamp!!).atZone(zone)
        assertEquals(LocalDate.of(2026, 9, 10), start.toLocalDate())
        assertEquals(0, start.hour)
        assertEquals(LocalDate.of(2026, 9, 14), end.toLocalDate())
        assertEquals(20, end.hour)
        assertEquals(37, end.minute)
    }

    @Test
    fun weekStartsOnMonday() {
        val now = ZonedDateTime.of(2026, 9, 9, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("이번주", 0, 0, "week", "calendar")),
            now = now
        )
        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!)
            .atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 9, 7), start)
    }

    @Test
    fun nextWeekAlsoStartsOnMonday() {
        val now = ZonedDateTime.of(2026, 9, 9, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val resolved = TemporalQueryResolver.resolve(
            listOf(TemporalCondition("다음주", 1, 1, "week", "calendar")),
            now = now
        )
        val start = java.time.Instant.ofEpochMilli(resolved.hardStartTimestamp!!)
            .atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.of(2026, 9, 14), start)
    }
}
