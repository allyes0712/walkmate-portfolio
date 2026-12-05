package com.example.chatagent.feature.chat.retrieval.temporal

import java.time.ZonedDateTime
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TemporalMlInterpreterTest {
    @Test fun kotlinMatchesExportedPythonPredictions() {
        val input = checkNotNull(javaClass.getResourceAsStream("/temporal/python_parity.jsonl"))
        var count = 0
        input.bufferedReader(Charsets.UTF_8).useLines { lines -> lines.forEach { line ->
            val row = JSONObject(line)
            val text = row.getString("evidence")
            val quantity = TemporalQuantityNormalizer.normalize(text)
            assertEquals(text, row.getString("normalized"), quantity.normalized)
            assertEquals(text, row.getString("status"), quantity.status)
            assertEquals(text, if (row.isNull("quantity")) null else row.getInt("quantity"), quantity.amount)
            val expected = row.getJSONObject("prediction")
            val actual = TemporalSvmClassifier.bundled.classify(text).toJson()
            expected.keys().forEach { key -> assertEquals("$text / $key", expected.get(key), actual.get(key)) }
            count++
        } }
        assertTrue("Parity corpus must include the training surfaces and probes", count >= 660)
    }

    @Test fun lexicalOnlyInputNeverCallsClassifier() {
        val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf("어제"), timeEvidence = listOf("방금"))) {
            error("Must not call classifier")
        }
        assertTrue(result.conditions.isEmpty())
        assertEquals(RecencyHint.VERY_RECENT, result.lexical.recencyHint)
        assertEquals(setOf(-1), result.lexical.relativeDayOffsets)
    }

    @Test fun vaguePastStaysRecentForEveryScope() {
        for (text in listOf("얼마 전", "며칠 전", "며칠 전에", "한두 달 전")) {
            for (scope in listOf(null, TemporalScope.POINT, TemporalScope.SPAN)) {
                val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf(text), dateScope = scope))
                val query = TemporalQueryResolver.resolve(result.conditions, result.lexical, 1791525600000L)
                assertEquals(text, RecencyHint.RECENT, query.recencyHint)
                assertNull(text, query.hardStartTimestamp)
                assertNull(text, query.hardEndTimestamp)
            }
        }
    }

    @Test fun durationIsNotConsumedAsClock() {
        for (text in listOf("3시간 전", "13시간 전", "23시간 후")) {
            assertNull(text, ExplicitClockParser.parse(text))
            assertFalse(text, MinimalTemporalExtractor.extract(text).timeEvidence.any { it.matches(Regex("\\d+시")) })
            val result = TemporalMlInterpreter.interpret(TemporalEvidence(timeEvidence = listOf(text)))
            assertEquals(text, 1, result.conditions.size)
            assertNull(text, result.lexical.explicitClock)
            assertEquals(text, "hour", result.conditions.single().unit)
        }
        assertEquals(13, ExplicitClockParser.parse("13시")?.hour)
        assertEquals(15, ExplicitClockParser.parse("오후 3시 반")?.hour)
        val now = ZonedDateTime.of(2026, 10, 9, 15, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val result = TemporalMlInterpreter.interpret(TemporalEvidence(timeEvidence = listOf("13시간 전")))
        val query = TemporalQueryResolver.resolve(result.conditions, result.lexical, now)
        assertEquals(now - 13 * 3600000L - 60000, query.hardStartTimestamp)
        assertEquals(now - 13 * 3600000L + 60000, query.hardEndTimestamp)
        assertNull(query.clockStartMinuteOfDay)
    }

    @Test fun newNumbersAndKoreanQuantitiesWork() {
        for ((text, amount) in listOf("123일 전" to 123, "1001시간 후" to 1001, "열세 시간 전" to 13, "이십칠 개월 전" to 27)) {
            val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf(text)))
            assertEquals(text, amount, result.conditions.single().amount)
        }
    }

    @Test fun unsupportedQuantitiesAndClassifierFailurePreserveSemanticEvidence() {
        for (text in listOf("1.5시간 전", "3~5일 전", "3시간 30분 전", "2147483648일 전")) {
            val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf(text)))
            assertTrue(text, result.conditions.isEmpty())
            assertEquals(listOf(text), result.semanticEvidence)
        }
        val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf("13일 전"))) { error("model unavailable") }
        assertEquals(listOf("13일 전"), result.semanticEvidence)
    }

    @Test fun eventAndMultiEvidenceRetainOriginalContract() {
        val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf("13일 전", "비 오던 날", "13일 전"), timeEvidence = listOf("저녁")))
        assertEquals(listOf("13일 전", "비 오던 날"), result.classifications.map { it.evidence })
        assertFalse(result.classifications.last().isTemporal)
        assertEquals(listOf("13일 전"), result.conditions.map { it.evidence })
        assertEquals(DayPart.EVENING, result.lexical.dayPart?.dayPart)
        assertEquals(2, JSONObject(result.rawResult).getJSONArray("conditions").length())
    }
}
