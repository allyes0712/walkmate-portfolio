package com.example.chatagent.feature.chat

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.application.*
import com.example.chatagent.feature.chat.agent.*
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.query.*
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.test.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AgentLoopSessionTest {
    @Test fun searchThenRecommendThenFinishUsesRealToolsAndCommitsOnlyFinalAnswer() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val sourceTime = LocalDate.now().minusDays(3).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val history = FakeHistory().apply { records.value = listOf(
            HistoryItem(id = "source", timestamp = sourceTime, locationAddress = "봉천동", isWalkRecord = true,
                walkDistanceMeters = 1000f, routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.505, 127.0))),
            HistoryItem(id = "alternative", timestamp = sourceTime + 86400000, locationAddress = "봉천동", isWalkRecord = true,
                walkDistanceMeters = 1100f, routePoints = listOf(LatLng(37.51, 127.01), LatLng(37.515, 127.01)))
        ) }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, FakeProcessor(), AiTaskGate(),
            FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = { RecommendationContext(System.currentTimeMillis(),37.5,127.0) },
            computationDispatcher = StandardTestDispatcher(testScheduler)), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT_LOOP)
        chat.sendMessage("3일전 산책 기록 찾아서 비슷한 경로 추천해줘")
        runCurrent()
        engine.done!!("""{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["location"]},"date":{"evidence":["3일전"],"scope":"point"}}}""",1,1)
        runCurrent()
        assertEquals(2, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("source"))
        assertEquals(0, memory.messages.count { it.role == "assistant" })
        engine.done!!("""{"tool_calls":[{"function":"recommend","arguments":{"domains":["ROUTE"],"action":"NEW","reference_history_id":"source"}}]}""",1,1)
        runCurrent()
        assertEquals(3, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("alternative"))
        assertEquals(0, memory.messages.count { it.role == "assistant" })
        engine.done!!("""{"tool":"finish","arguments":{"text":"봉천동의 다른 산책 경로를 찾았어."}}""",1,1)
        runCurrent()
        assertFalse(chat.uiState.value.isGenerating)
        assertEquals(1, memory.messages.count { it.role == "assistant" })
        assertEquals("alternative", chat.uiState.value.messages.last().routeHistoryId)
        assertEquals("AGENT_LOOP_FINISH", chat.uiState.value.memoryInspector.lastQueryStatus)
        assertTrue(chat.uiState.value.memoryInspector.lastQueryTrace.any { it.stage == "AgentLoop · 호출 형식 정규화" })
        assertEquals(2, chat.uiState.value.memoryInspector.lastQueryTrace.count { it.stage.endsWith("결과") })
        chat.close()
    }

    @Test fun unknownReferenceCannotReachRecommendationAndFutureDateRequiresQuestion() = runTest {
        var calls = 0
        val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = { calls++; RecommendationContext(1) }), backgroundScope)
        runCurrent()
        val raw = """{"tool":"recommend","context":"auto","arguments":{"recommend":{"domains":["ROUTE"]}}}"""
        val action = QueryToolAgent.parse(raw,"내일 추천")!!
        val unknown = chat.executeAgentTool(AgentToolCall("recommend", action, JSONObject().put("reference_history_id","invented")), "내일 추천", emptyList(), emptyList())
        assertEquals("invalid_arguments",unknown.json.getString("status"))
        val future = chat.executeAgentTool(AgentToolCall("recommend",action,JSONObject()),"내일 추천",emptyList(),emptyList())
        assertEquals("needs_clarification",future.json.getString("status"))
        assertEquals(0,calls)
        chat.close()
    }

    @Test fun emptySearchCallRepairsToLastWeekMusicAggregateAndReturnsResultToModel() = runTest {
        val engine = FakeEngine()
        val lastWeek = LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            .minusDays(2).atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val history = FakeHistory().apply { records.value = listOf(
            HistoryItem(id="a", timestamp=lastWeek, mediaTitle="최다곡"),
            HistoryItem(id="b", timestamp=lastWeek+1000, mediaTitle="최다곡"),
            HistoryItem(id="c", timestamp=lastWeek+2000, mediaTitle="다른곡")
        ) }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, FakeMemory(), FakeProcessor(), AiTaskGate(),
            FakeModels(), FakeTelemetry, elapsedMillis={1L}, computationDispatcher=StandardTestDispatcher(testScheduler)), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.TOOL_AGENT_LOOP)
        chat.sendMessage("지난주에 내가 가장 많이 들은 음악이 뭐야?")
        runCurrent()
        engine.done!!("""{"tool":"search_history","arguments":{}}""",1,1)
        runCurrent()
        assertEquals(2, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("arguments가 비었습니다"))
        assertTrue(engine.prompts.last().contains("rejected_output"))
        assertFalse(chat.uiState.value.memoryInspector.lastQueryTrace.first().parsed)
        engine.done!!("""{"tool":"aggregate_history","context":"auto","arguments":{"request":{"outputs":["media"],"aggregations":[{"operator":"top_count","field":"media","limit":1}]},"date":{"evidence":["지난주"],"scope":"point"}}}""",1,1)
        runCurrent()
        assertEquals("status=${chat.uiState.value.memoryInspector.lastQueryStatus}; notice=${chat.uiState.value.notice}; trace=${chat.uiState.value.memoryInspector.lastQueryTrace.map { it.stage to it.rawResult }}", 3, engine.jsonCalls)
        assertTrue(engine.prompts.last().contains("최다곡 2회"))
        engine.done!!("""{"tool":"finish","arguments":{"text":"지난주에는 최다곡을 2회로 가장 많이 들었어."}}""",1,1)
        runCurrent()
        assertEquals("AGENT_LOOP_FINISH",chat.uiState.value.memoryInspector.lastQueryStatus)
        chat.close()
    }
}
