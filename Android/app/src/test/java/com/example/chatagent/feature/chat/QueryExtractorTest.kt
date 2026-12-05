package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryExtractorTest {
    @Test
    fun genericWeatherNounWithoutOutputsBecomesRequestedOutput() {
        val userMessage = "odd 들으면서 산책한 날 날씨가 어땠어?"
        val parsed = QueryExtractor.parse(
            """{"media":{"evidence":["odd"]},"activity":{"evidence":["산책한"]},"weather":{"evidence":["날씨"]}}"""
        )!!

        val normalized = QueryExtractor.normalizeModelOutput(parsed, userMessage)!!

        assertEquals(listOf("WEATHER"), normalized.request.outputs)
        assertEquals(listOf("ACTIVITY", "MEDIA"), normalized.conditions.map { it.field })

        val withParticle = QueryExtractor.parse(
            """{"media":{"evidence":["odd"]},"activity":{"evidence":["산책한"]},"weather":{"evidence":["날씨가"]}}"""
        )!!
        val normalizedParticle = QueryExtractor.normalizeModelOutput(withParticle, userMessage)!!
        assertEquals(listOf("WEATHER"), normalizedParticle.request.outputs)
        assertTrue(normalizedParticle.conditions.none { it.field == "WEATHER" })
    }

    @Test
    fun actualWeatherDescriptionRemainsASearchCondition() {
        val parsed = QueryExtractor.parse(
            """{"request":{"type":"retrieve"},"weather":{"evidence":["추웠던"]},"activity":{"evidence":["산책한"]}}"""
        )!!

        val normalized = QueryExtractor.normalizeModelOutput(parsed, "추웠던 날 산책한 기록이 뭐였지?")!!

        assertTrue(normalized.request.outputs.isEmpty())
        assertTrue(normalized.conditions.any { it.field == "WEATHER" && it.evidence == "추웠던" })
    }

    @Test
    fun `user text in request evidence does not validate empty retrieval`() {
        val raw = """{"request":{"type":"retrieve","evidence":"고양이 보러간날 언제야?","outputs":[],"aggregations":[]},"date":{"evidence":[]},"activity":{"evidence":[]}}"""
        assertEquals(null, QueryExtractor.parseModelOutput(raw, "고양이 보러간날 언제야?"))
    }

    @Test
    fun `explicit total distance and time repairs retrieve classification without losing conditions`() {
        val parsed = QueryExtractor.parseModelOutput(
            raw = """{"request":{"type":"retrieve","outputs":["distance","time"],"aggregations":[]},"date":{"evidence":["지난주"],"scope":"point"},"activity":{"evidence":["산책"]}}""",
            userMessage = "지난주 산책 기록의 총 거리와 시간을 알려줘"
        )!!

        assertEquals("aggregate", parsed.request.type)
        assertEquals(listOf("DISTANCE", "DURATION"), parsed.request.outputs)
        assertEquals(listOf("DISTANCE", "DURATION"), parsed.request.aggregations.map { it.field })
        assertTrue(parsed.request.aggregations.all { it.operator == "sum" })
        assertEquals(listOf("지난주"), parsed.dateEvidence)
        assertEquals("ACTIVITY", parsed.conditions.single().field)
    }

    @Test
    fun `ordinary single record distance lookup remains retrieve`() {
        val parsed = QueryExtractor.parseModelOutput(
            raw = """{"request":{"type":"retrieve","outputs":["distance"],"aggregations":[]}}""",
            userMessage = "어제 산책 거리를 알려줘"
        )!!

        assertEquals("retrieve", parsed.request.type)
        assertTrue(parsed.request.aggregations.isEmpty())
    }

    @Test
    fun `total distance does not inherit a hallucinated duration output`() {
        val parsed = QueryExtractor.parseModelOutput(
            raw = """{"request":{"type":"retrieve","outputs":["distance","duration"],"aggregations":[]}}""",
            userMessage = "산책 기록의 총 거리를 알려줘"
        )!!

        assertEquals(listOf("DISTANCE"), parsed.request.outputs)
        assertEquals(listOf("DISTANCE"), parsed.request.aggregations.map { it.field })
    }

    @Test
    fun `non-walk activity is recovered as note and output noun is removed`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{"type":"retrieve","outputs":["weather"],"aggregations":[]},
              "date":{"evidence":[],"scope":null},
              "time":{"evidence":[],"scope":null},
              "activity":{"evidence":["고양이 만나러 간"]},
              "location":{"evidence":[]},
              "media":{"evidence":[]},
              "weather":{"evidence":["날씨가"]},
              "note":{"evidence":[]},
              "route":{"evidence":[]},
              "mood":{"evidence":[]}
            }
            """.trimIndent()
        )!!

        assertEquals(listOf("WEATHER"), parsed.request.outputs)
        assertEquals(1, parsed.conditions.size)
        assertEquals("NOTE", parsed.conditions.single().field)
        assertEquals("고양이 만나러 간", parsed.conditions.single().evidence)
    }

    @Test
    fun `explicit note evidence is parsed as note condition`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{"type":"retrieve","outputs":["weather"],"aggregations":[]},
              "note":{"evidence":["고양이 만나러 간"]},
              "weather":{"evidence":[]}
            }
            """.trimIndent()
        )!!

        assertEquals("NOTE", parsed.conditions.single().field)
    }

    @Test
    fun `concrete weather clue remains when weather is requested output`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{"type":"retrieve","outputs":["weather"],"aggregations":[]},
              "weather":{"evidence":["비 오던 날"]}
            }
            """.trimIndent()
        )!!

        assertTrue(parsed.conditions.any { it.field == "WEATHER" && it.evidence == "비 오던 날" })
    }

    @Test
    fun `field evidence accidentally nested in request is recovered`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{
                "type":"aggregate",
                "outputs":["media"],
                "aggregations":[{"operator":"top_count","field":"media","limit":1}],
                "date":{"evidence":[],"scope":null},
                "time":{"evidence":[],"scope":null},
                "activity":{"evidence":["산책하면서"]},
                "location":{"evidence":[]},
                "media":{"evidence":[]},
                "weather":{"evidence":[]},
                "note":{"evidence":[]},
                "route":{"evidence":[]},
                "mood":{"evidence":[]}
              }
            }
            """.trimIndent()
        )!!

        assertEquals("aggregate", parsed.request.type)
        assertEquals("top_count", parsed.request.aggregations.single().operator)
        assertEquals("ACTIVITY", parsed.conditions.single().field)
        assertEquals("산책하면서", parsed.conditions.single().evidence)
    }

    @Test
    fun `trailing comma does not discard temporal aggregate extraction`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{
                "type":"aggregate",
                "outputs":["media"],
                "aggregations":[{"operator":"top_count","field":"media","limit":1}],
              },
              "date":{"evidence":["지난 4일간"]},
              "time":{"evidence":[]}
            }
            """.trimIndent()
        )!!

        assertEquals("aggregate", parsed.request.type)
        assertEquals("top_count", parsed.request.aggregations.single().operator)
        assertEquals(listOf("지난 4일간"), parsed.dateEvidence)
    }

    @Test
    fun `plain extractor response becomes conversation without search conditions`() {
        val parsed = QueryExtractor.parseModelOutput(
            raw = "안녕하세요! 무엇을 도와드릴까요? </start_of_turn>",
            userMessage = "안녕!"
        )!!

        assertEquals("conversation", parsed.request.type)
        assertEquals("안녕!", parsed.request.evidence)
        assertTrue(parsed.conditions.isEmpty())
        assertTrue(parsed.dateEvidence.isEmpty())
        assertEquals(
            "안녕하세요! 무엇을 도와드릴까요?",
            QueryExtractor.plainConversationResponse("안녕하세요! 무엇을 도와드릴까요? </start_of_turn>")
        )
    }

    @Test
    fun `malformed json attempt remains a search extraction failure`() {
        val parsed = QueryExtractor.parseModelOutput(
            raw = "{\"request\":",
            userMessage = "야시장 갔던 날"
        )

        assertEquals(null, parsed)
    }

    @Test
    fun `most recent request evidence is recovered as temporal evidence`() {
        val parsed = QueryExtractor.parse(
            """{"request":{"type":"retrieve","evidence":"가장 최근","outputs":["record"]},"date":{"evidence":[],"scope":null}}"""
        )!!

        val temporal = QueryExtractor.validatedTemporalEvidence(parsed, "가장 최근 기록?")

        assertEquals(listOf("가장 최근"), temporal.dateEvidence)
        assertEquals(com.example.chatagent.feature.chat.retrieval.temporal.TemporalScope.POINT, temporal.dateScope)
        assertTrue(QueryExtractor.isLatestSingleEvidence("제일 최근 기록"))
        assertTrue(QueryExtractor.isLatestSingleEvidence("최신 기록"))
    }

    @Test
    fun `hallucinated temporal scope is discarded when evidence is absent from source`() {
        val parsed = QueryExtractor.parse(
            """{"request":{"type":"retrieve"},"date":{"evidence":["최근"],"scope":"span"},"time":{"evidence":[],"scope":"point"}}"""
        )!!

        val validated = QueryExtractor.validatedTemporalEvidence(parsed, "방금 기록도 했어!")

        assertTrue(validated.dateEvidence.isEmpty())
        assertTrue(validated.timeEvidence.isEmpty())
        assertEquals(null, validated.dateScope)
        assertEquals(null, validated.timeScope)
    }

    @Test
    fun `event evidence duplicated as date and note is not sent to temporal resolver`() {
        val parsed = QueryExtractor.parse(
            """
            {
              "request":{"type":"retrieve","outputs":["date"],"aggregations":[]},
              "date":{"evidence":["고양이 보러 간날"],"scope":"point"},
              "time":{"evidence":[],"scope":null},
              "note":{"evidence":["고양이 보러 간날"]}
            }
            """.trimIndent()
        )!!

        val temporal = QueryExtractor.validatedTemporalEvidence(
            parsed,
            "고양이 보러 간날이 언제지?"
        )

        assertTrue(temporal.dateEvidence.isEmpty())
        assertEquals(null, temporal.dateScope)
        assertEquals("NOTE", parsed.conditions.single().field)
    }

    @Test
    fun `event day in date slot becomes note search and keeps requested date output`() {
        val parsed = QueryExtractor.parseModelOutput(
            """{"request":{"type":"retrieve","evidence":"고양이 만나러간날언제지","outputs":["date"],"aggregations":[]},"date":{"evidence":["고양이 만나러간날"],"scope":"point"},"note":{"evidence":[]}}""",
            "고양이 만나러간날언제지"
        )!!

        assertEquals(listOf("DATE"), parsed.request.outputs)
        assertTrue(parsed.dateEvidence.isEmpty())
        assertEquals(null, parsed.dateScope)
        assertEquals(listOf("고양이 만나러간날"), parsed.conditions.map { it.evidence })
        assertEquals("NOTE", parsed.conditions.single().field)
    }

    @Test
    fun `explicit calendar date remains a date constraint`() {
        val parsed = QueryExtractor.parseModelOutput(
            """{"request":{"type":"retrieve","outputs":["date"]},"date":{"evidence":["지난주"],"scope":"point"},"note":{"evidence":["고양이"]}}""",
            "지난주 고양이 만나러 간 날 언제지?"
        )!!

        assertEquals(listOf("지난주"), parsed.dateEvidence)
        assertEquals("NOTE", parsed.conditions.single().field)
    }

    @Test
    fun `overlapping event note is kept once when model also puts it in date`() {
        val parsed = QueryExtractor.parseModelOutput(
            """{"request":{"type":"retrieve","outputs":["date"]},"date":{"evidence":["고양이 만나러 간 날"],"scope":"point"},"note":{"evidence":["고양이 만나러 간"]}}""",
            "고양이 만나러 간 날 언제지?"
        )!!

        assertTrue(parsed.dateEvidence.isEmpty())
        assertEquals(1, parsed.conditions.size)
        assertEquals("고양이 만나러 간", parsed.conditions.single().evidence)
    }

    @Test
    fun `requested output cannot be routed as a conversation`() {
        val parsed = QueryExtractor.parseModelOutput(
            """{"request":{"type":"conversation","outputs":["date"]},"note":{"evidence":["고양이 만나러 간"]}}""",
            "고양이 만나러 간 날 언제지?"
        )!!

        assertEquals("retrieve", parsed.request.type)
        assertEquals(listOf("DATE"), parsed.request.outputs)
    }
}
