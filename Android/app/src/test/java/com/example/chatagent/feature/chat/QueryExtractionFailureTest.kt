package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.sendMessage

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.test.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class QueryExtractionFailureTest {
    @Test fun evidenceListIsParsedButEmptyLookupStillGetsModelRepair() {
        val raw = """{"request":{"type":"retrieve","evidence":[],"outputs":[],"aggregations":[]},"recommend":{"domains":[],"action":"NEW","sentiment":"NONE","evidence":""},"date":{"evidence":[]},"activity":{"evidence":[]}}"""
        val extractor = com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
        assertEquals("", extractor.parse(raw)?.request?.evidence)
        assertNull(extractor.parseModelOutput(raw, "오늘 산책했는데 진짜 시원하더라"))
        val list = """{"request":{"type":"conversation","evidence":["오늘","산책했는데"]},"date":{"evidence":["오늘"]},"activity":{"evidence":["산책"]}}"""
        assertEquals("오늘 산책했는데", extractor.parseModelOutput(list, "오늘 산책했는데 진짜 시원하더라")?.request?.evidence)
    }

    @Test fun missingFinalBracePreservesModelIntentAndNestedConstraints() {
        val parsed = com.example.chatagent.feature.chat.retrieval.query.QueryExtractor.parse(
            """{"request":{"type":"recommend"},"recommend":{"domains":["ROUTE"],"date":{"evidence":["내일"],"scope":"point"},"location":{"evidence":["낙성대"]}}"""
        )!!
        assertNull(com.example.chatagent.feature.chat.retrieval.query.QueryExtractor.parse(
            """{"request":{"type":"recommend"},"location":{"evidence":["낙성"""))
        assertEquals("recommend", parsed.request.type)
        assertEquals(listOf("내일"), parsed.dateEvidence)
        assertEquals("낙성대", parsed.conditions.single().value)
        assertNull(com.example.chatagent.feature.chat.retrieval.query.QueryExtractor.parse("""{"request":{"type":"recom"""))
    }

    @Test fun malformedOutputCanBeRepairedByModelWithoutKeywordRouting() = runTest {
        val engine = FakeEngine()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.sendMessage("걸을 만한 곳이 있을까?")
        runCurrent()
        engine.done!!("{broken", 0, 1)
        runCurrent()
        assertEquals(2, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("걸을 만한 곳이 있을까?"))
        engine.done!!("""{"type":"recommend"}""", 1, 1)
        runCurrent()
        engine.done!!("""{"domains":["ROUTE"],"action":"NEW","sentiment":"NONE"}""", 1, 1)
        chat.uiState.first { !it.isGenerating }
        assertTrue(chat.uiState.value.messages.last().text.contains("추천할 산책 경로"))
        assertEquals("recommend", chat.uiState.value.memoryInspector.lastExtractedSearchQuery?.request?.type)
        chat.close()
    }

    @Test fun emptyOrMalformedExtractionNeverFallsBackToHistoryCandidates() = runTest {
        for (raw in listOf("", "{broken")) {
            val engine = FakeEngine()
            val memory = FakeMemory()
            val history = FakeHistory().apply { records.value = (1..3).map { HistoryItem(id = "walk$it", timestamp = it.toLong(), isWalkRecord = true) } }
            val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, FakeProcessor(),
                AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
            runCurrent()
            chat.sendMessage("지금 산책할건데 어디로 갈까?")
            runCurrent()
            assertEquals(1, engine.jsonCalls)
            engine.done!!(raw, 0, 1)
            runCurrent()
            assertEquals(2, engine.jsonCalls)
            engine.done!!(raw, 0, 1)
            chat.uiState.first { !it.isGenerating }
            assertTrue(chat.uiState.value.messages.last().text.contains("발화를 해석하지 못했어요"))
            assertEquals("QUERY_EXTRACTION_FAILED", chat.uiState.value.memoryInspector.lastQueryStatus)
            assertFalse(chat.uiState.value.memoryInspector.lastEmbeddingSearchAttempted)
            assertTrue(chat.conversationContext.candidateHistoryIds.isEmpty())
            assertEquals("지금 산책할건데 어디로 갈까?", memory.messages.single().text)
            assertEquals("user", memory.messages.single().role)
            chat.close()
        }
    }
}
