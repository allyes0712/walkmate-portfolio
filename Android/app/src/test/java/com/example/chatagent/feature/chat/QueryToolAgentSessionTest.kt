package com.example.chatagent.feature.chat

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.application.*
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class QueryToolAgentSessionTest {
    @Test fun oneDecisionReachesAnswerAndClearsOldContext() = runTest {
        val engine = FakeEngine()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT)
        chat.conversationContext = ConversationContext(activeHistoryIds = listOf("old"))
        chat.sendMessage("다른 얘기 하자")
        runCurrent()
        assertEquals(1, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("active=[old]"))
        engine.done!!("""{"tool":"continue_conversation","context":"clear","arguments":{}}""", 1, 1)
        runCurrent()
        assertEquals(1, engine.jsonCalls)
        assertTrue(chat.conversationContext.activeHistoryIds.isEmpty())
        assertNull(chat.uiState.value.selectedHistoryId)
        engine.done!!("어떤 얘기를 해볼까?", 1, 1)
        runCurrent()
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }
    @Test fun malformedDecisionHasOnlyOneRepairAndNoUnscopedSearch() = runTest {
        val engine = FakeEngine()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT)
        chat.sendMessage("어제 기록 찾아줘")
        runCurrent()
        engine.done!!("{broken", 1, 1)
        runCurrent()
        assertEquals(2, engine.jsonCalls)
        engine.done!!("{broken", 1, 1)
        runCurrent()
        assertEquals(2, engine.jsonCalls)
        assertFalse(chat.uiState.value.isGenerating)
        assertEquals("QUERY_EXTRACTION_FAILED", chat.uiState.value.memoryInspector.lastQueryStatus)
        chat.close()
    }

    @Test fun recentDialogueExcludesCurrentProgressAndRoutesAcceptanceToRecommendation() = runTest {
        val engine = FakeEngine()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT)
        chat.updateState { state -> state.copy(messages = listOf(
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "오래된조건", isUser = true),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "오래된응답", isUser = false),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "오늘은 쉬고 싶어", isUser = true),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "편하게 쉬자", isUser = false),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "음악 추천해줘", isUser = true),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "어떤 장르가 좋아?", isUser = false),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "잔잔한 음악", isUser = true),
            com.example.chatagent.feature.chat.domain.ChatMessage(text = "재즈로 추천해줄까?", isUser = false)
        )) }
        chat.sendMessage("응")
        runCurrent()
        val prompt = engine.prompts.last()
        assertTrue(prompt.contains("assistant: 재즈로 추천해줄까?"))
        assertTrue(prompt.contains("user: 음악 추천해줘"))
        assertFalse(prompt.contains("오래된조건"))
        assertFalse(prompt.contains("assistant: " + com.example.chatagent.feature.chat.domain.ChatMessages.Status.interpreting))
        assertFalse(prompt.contains("user: 응"))
        engine.done!!("""{"tool":"recommend","context":"keep","arguments":{"recommend":{"domains":["MUSIC"]},"media":{"evidence":["재즈"]}}}""", 1, 1)
        runCurrent()
        val query = chat.uiState.value.memoryInspector.lastExtractedSearchQuery!!
        assertEquals("recommend", query.request.type)
        assertEquals("재즈", query.conditions.single().value)
        assertEquals(1, engine.jsonCalls)
        chat.close()
    }

    @Test fun explicitAgentSearchWithTypoReachesTemporalLookupDespiteActiveHistory() = runTest {
        val engine = FakeEngine()
        val backing = FakeHistory().apply {
            records.value = listOf(com.example.chatagent.feature.history.domain.HistoryItem(
                id = "active", timestamp = System.currentTimeMillis(), note = "현재 추천 경로"
            ))
        }
        var temporalLookups = 0
        val history = object : com.example.chatagent.feature.chat.retrieval.ChatHistoryStore by backing {
            override suspend fun searchTimestampCandidateIds(
                temporal: com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
            ): List<String> {
                temporalLookups++
                return backing.searchTimestampCandidateIds(temporal)
            }
        }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            computationDispatcher = StandardTestDispatcher(testScheduler)), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT)
        chat.conversationContext = ConversationContext(activeHistoryIds = listOf("active"))
        chat.sendMessage("3일전에 걸었던 길 걷고싶은데 거기가 어디엿지")
        runCurrent()
        engine.done!!("""{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["location"]},"activity":{"evidence":["걷고싶은데"]},"date":{"evidence":["3일전"]}}}""", 1, 1)
        runCurrent()
        assertEquals(1, temporalLookups)
        assertEquals(true, chat.uiState.value.memoryInspector.lastTemporalSqlApplied)
        assertFalse(chat.uiState.value.memoryInspector.lastQueryStatus.contains("ACTIVE_CONTEXT_RETRIEVE_GUARD"))
        assertEquals("retrieve", chat.uiState.value.memoryInspector.lastExtractedSearchQuery?.request?.type)
        chat.close()
    }
}
