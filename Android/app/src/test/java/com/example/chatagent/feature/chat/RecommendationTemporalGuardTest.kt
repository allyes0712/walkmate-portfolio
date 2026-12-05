package com.example.chatagent.feature.chat

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.application.*
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecommendationTemporalGuardTest {
    @Test fun futureDateTokensArePreserved() {
        listOf("내일", "모레", "글피").forEach {
            assertEquals(listOf(it), MinimalTemporalExtractor.extract("${it} 산책할래").dateEvidence)
        }
    }

    @Test fun omittedTomorrowCannotExecuteCurrentRecommendationButAcceptanceCan() = runTest {
        val engine = FakeEngine()
        var recommendationCalls = 0
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = {
                recommendationCalls++
                RecommendationContext(100, 37.5, 127.0)
            }, computationDispatcher = StandardTestDispatcher(testScheduler)), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT)
        chat.sendMessage("내일 산책할건데 경로 추천좀 해줄랭")
        runCurrent()
        // Real observed tool output omitted date even though it occurs in the request.
        val raw = """{"tool":"recommend","context":"auto","arguments":{"recommend":{"domains":["ROUTE"],"action":"NEW","sentiment":"NEUTRAL"}}}"""
        engine.done!!(raw, 1, 1)
        runCurrent()
        assertEquals(0, recommendationCalls)
        assertFalse(chat.uiState.value.isGenerating)
        assertTrue(chat.uiState.value.messages.last().text.contains("현재 기준으로 추천해줄까"))
        assertNull(chat.uiState.value.messages.last().routeHistoryId)

        chat.sendMessage("웅")
        runCurrent()
        assertTrue(engine.prompts.last().contains("현재 기준으로 추천해줄까"))
        engine.done!!(raw, 1, 1)
        runCurrent()
        assertEquals(1, recommendationCalls)
        assertFalse(chat.uiState.value.messages.last().text.contains("현재 기준으로 추천해줄까"))
        chat.close()
    }
}
