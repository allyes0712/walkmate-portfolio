package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractionResult
import com.example.chatagent.feature.chat.retrieval.query.QueryInterpretationCoordinator
import com.example.chatagent.feature.chat.retrieval.query.RequestClassifier
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CombinedQueryInterpretationTest {
    private fun coordinator(engine: FakeEngine, onStage: (String) -> Unit = {}) = QueryInterpretationCoordinator(
        FakeModels(), engine, ModelSwitchCoordinator(engine, FakeEmbedding()), onStage
    )

    @Test fun hourDurationUsesLocalTemporalMlInsteadOfClockOrLlm() = runTest {
        val engine = FakeEngine()
        val stages = mutableListOf<String>()
        val interpretation = coordinator(engine, stages::add).interpretTemporal(
            com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence(timeEvidence = listOf("13시간 전")))
        assertEquals(0, engine.jsonCalls)
        assertTrue(engine.prompts.isEmpty())
        assertEquals(listOf("TemporalML · 시간 조건 해석"), stages)
        assertEquals(13, interpretation.conditions.single().amount)
        assertEquals("hour", interpretation.conditions.single().unit)
        assertEquals(null, interpretation.lexical.explicitClock)
    }

    @Test fun emptyRetrieveExtractionIsRetriedInsteadOfAccepted() = runTest {
        val engine = FakeEngine()
        var result: QueryExtractionResult? = null
        val stages = mutableListOf<String>()
        val job = launch { result = coordinator(engine, stages::add).extract("고양이 보러간날 언제야?", true, false) }

        runCurrent()
        engine.done!!("""{"type":"retrieve"}""", 1, 1)
        runCurrent()
        engine.done!!("""{"request":{"outputs":[]},"date":{"evidence":[]},"activity":{"evidence":[]}}""", 1, 1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("이전 출력에서 필요한 값이 누락"))
        engine.done!!("""{"request":{"outputs":["date"]},"activity":{"evidence":["고양이 보러간"]}}""", 1, 1)
        job.join()

        assertEquals(listOf("DATE"), result?.query?.request?.outputs)
        assertEquals("NOTE", result?.query?.conditions?.single()?.field)
        assertEquals(listOf(true, false, true), result?.trace?.map { it.parsed })
        assertEquals(3, engine.jsonCalls)
        assertEquals(listOf("RequestClassifier · 요청 분류", "QExtractor · 검색 조건 추출", "QExtractor · 검색 조건 추출 재시도"), stages)
    }

    @Test fun dateQuestionIsClassifiedThenExtracted() = runTest {
        val engine = FakeEngine()
        var result: QueryExtractionResult? = null
        val job = launch { result = coordinator(engine).extract("고양이 만나러 간 날 언제지?", true, false) }

        runCurrent()
        assertTrue(engine.prompts.single().contains("주된 목적을 하나로 분류"))
        engine.done!!("""{"type":"retrieve"}""", 1, 1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("request.type:"))
        engine.done!!("""{"request":{"outputs":["date"]},"activity":{"evidence":["고양이 만나러 간"]}}""", 1, 1)
        job.join()

        val query = result?.query
        assertNotNull(query)
        assertEquals("retrieve", query?.request?.type)
        assertEquals(listOf("DATE"), query?.request?.outputs)
        assertTrue(query!!.dateEvidence.isEmpty())
        assertEquals("NOTE", query.conditions.single().field)
        assertEquals(2, result?.trace?.size)
        assertEquals(2, engine.jsonCalls)
    }

    @Test fun recommendationUsesSeparateExtractor() = runTest {
        val engine = FakeEngine()
        var result: QueryExtractionResult? = null
        val job = launch { result = coordinator(engine).extract("오늘 산책할 곳 추천해줘", true, false) }

        runCurrent()
        engine.done!!("""{"type":"recommend"}""", 1, 1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("## domains"))
        engine.done!!("""{"domains":["ROUTE"],"action":"NEW","sentiment":"NONE","evidence":"추천해줘","date":{"evidence":["오늘"]},"activity":{"evidence":["산책"]}}""", 1, 1)
        job.join()

        val query = result!!.query!!
        assertEquals("recommend", query.request.type)
        assertEquals(listOf("ROUTE"), query.recommend.domains)
        assertEquals("추천해줘", query.recommend.evidence)
        assertTrue(query.request.outputs.isEmpty())
        assertEquals(listOf("오늘"), query.dateEvidence)
        assertEquals("ACTIVITY", query.conditions.single().field)
        assertEquals(2, engine.jsonCalls)
    }

    @Test fun conversationExtractsOnlyLinkingCluesAfterClassification() = runTest {
        val engine = FakeEngine()
        var result: QueryExtractionResult? = null
        val job = launch { result = coordinator(engine).extract("오늘 산책했는데 시원하더라", true, false) }

        runCurrent()
        engine.done!!("""{"type":"conversation"}""", 1, 1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("기존 기록이나 주제에 연결"))
        engine.done!!("""{"date":{"evidence":["오늘"],"scope":"point"},"activity":{"evidence":["산책"]}}""", 1, 1)
        job.join()

        val query = result!!.query!!
        assertEquals("conversation", query.request.type)
        assertTrue(query.request.outputs.isEmpty())
        assertEquals(listOf("오늘"), query.dateEvidence)
        assertEquals("ACTIVITY", query.conditions.single().field)
        assertEquals(2, engine.jsonCalls)
    }

    @Test fun combinedResultRequiresValidTypeAndRecommendation() {
        assertEquals(null, RequestClassifier.parse("""{"request":{"type":"lookup"}}""", "어제 어디 갔지?"))
        assertEquals("recommend", RequestClassifier.parse("""{"type":"recommend"}""", "어디로 갈까?")?.type)
        val decision = RequestClassifier.parse(
            """{"request":{"type":"recommend"},"recommend":{"domains":["ROUTE"],"action":"ALTERNATIVE","evidence":"다른 경로로 골라줘"}}""",
            "다른 경로 추천해줘"
        )!!
        assertEquals("다른 경로 추천해줘", decision.recommend.evidence)
    }
}
