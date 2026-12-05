package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.completeRecommendation
import com.example.chatagent.feature.chat.application.previousRecommendation
import com.example.chatagent.feature.chat.application.recommendWalk
import com.example.chatagent.feature.chat.application.sendMessage

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.data.db.*
import com.example.chatagent.feature.memory.data.db.*
import com.example.chatagent.platform.database.conversation.*
import com.example.chatagent.feature.chat.recommendation.MusicObservation
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot
import com.example.chatagent.feature.chat.recommendation.WalkRecommendationPlanner
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import com.example.chatagent.feature.chat.retrieval.query.QueryRecommendation
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RecommendationFeedbackTest {
    private fun walk(id: String, lat: Double, length: Float = 900f) = HistoryItem(id = id,
        timestamp = 1, isWalkRecord = true, walkDistanceMeters = length,
        routePoints = listOf(LatLng(lat, 127.0), LatLng(lat + .005, 127.0)))
    private val context = RecommendationContext(100, 37.5, 127.0)

    @Test fun excludesEntireRouteIncludingReverseAndNeverRepeatsWhenExhausted() {
        val a = walk("a", 37.5)
        val b = a.copy(id = "b", routePoints = a.routePoints.reversed())
        val c = walk("c", 37.52)
        val result = WalkRecommendationPlanner.recommend(listOf(a,b,c), emptyList(), context, setOf("a"))!!
        assertEquals("c", result.history.id)
        assertNull(WalkRecommendationPlanner.recommend(listOf(a,b,c), emptyList(), context, setOf("a","c")))
    }
    @Test fun closerAndShorterAreHardConstraintsWithNoFallback() {
        val near = walk("near", 37.5, 500f); val far = walk("far", 37.52, 1200f)
        val records = listOf(near, far)
        assertEquals("near", WalkRecommendationPlanner.recommend(records, emptyList(), context,
            setOf("far"), closerThanRouteId = "far")!!.history.id)
        assertNull(WalkRecommendationPlanner.recommend(records, emptyList(), context,
            setOf("near"), closerThanRouteId = "near"))
        assertNull(WalkRecommendationPlanner.recommend(records, emptyList(), context.copy(latitude = null),
            closerThanRouteId = "far"))
        assertEquals("near", WalkRecommendationPlanner.recommend(records, emptyList(), context, maxRouteMeters = 900.0)!!.history.id)
        assertNull(WalkRecommendationPlanner.recommend(records, emptyList(), context, maxRouteMeters = 500.0))
    }
    @Test fun snapshotRoundTripKeepsExclusionsAndConstraints() {
        val snapshot = RecommendationSnapshot(listOf("ROUTE"), listOf("r"), excludedRouteIds = listOf("old"),
            locationValues = listOf("성수"), action = "SHORTER", parentMessageId = "parent", maxRouteMeters = 1200.0)
        assertEquals(snapshot, RecommendationSnapshot.decode(snapshot.encode()))
        assertEquals("NEW", QueryExtractor.parse("""{"request":{"type":"recommend"}}""")!!.recommend.action)
        assertEquals("ALTERNATIVE", QueryExtractor.parse("""{"request":{"type":"recommend"},"recommend":{"action":"alternative"}}""")!!.recommend.action)
    }

    @Test fun feedbackUsesPreviousResultPersistsParentAndRestoresAcrossSessions() = runTest {
        val memory = FakeMemory(); val engine = FakeEngine()
        val history = FakeHistory().apply { records.value = listOf(walk("a",37.5),walk("b",37.52)) }
        fun session() = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = { context }), backgroundScope)
        val chat = session(); runCurrent()
        chat.recommendWalk(); chat.uiState.first { !it.isGenerating }
        val first = chat.uiState.value.messages.last()
        chat.sendMessage("좋긴 한데 다른 경로도 보여줘"); runCurrent()
        assertTrue(engine.prompts.last().contains("직전 추천 문맥"))
        assertTrue(engine.prompts.last().contains("hasRoute"))
        engine.done!!("""{"type":"recommend"}""",1,1)
        runCurrent()
        assertTrue(engine.prompts.last().contains("## domains"))
        engine.done!!("""{"domains":["ROUTE"],"action":"ALTERNATIVE","sentiment":"POSITIVE","evidence":"좋긴 한데 다른 경로도 보여줘"}""",1,1)
        chat.uiState.first { !it.isGenerating }
        val next = chat.uiState.value.messages.last()
        assertNotEquals(first.routeHistoryId, next.routeHistoryId)
        assertEquals(first.id, next.recommendation!!.parentMessageId)
        assertEquals("POSITIVE", next.recommendation!!.sentiment)
        assertTrue(next.recommendation!!.excludedRouteIds.contains(first.routeHistoryId))
        val feedbackId = chat.uiState.value.messages.last { it.isUser }.id
        assertEquals("ALTERNATIVE", RecommendationSnapshot.decode(memory.recommendationEvents.getValue(feedbackId))!!.action)
        assertEquals(first.recommendation!!.routeIds, RecommendationSnapshot.decode(memory.recommendationEvents.getValue(feedbackId))!!.routeIds)
        memory.latest = ConversationEntity(chat.currentConversationId,1,null,next.routeHistoryId)
        chat.close()
        val restored = session(); runCurrent()
        assertEquals(next.recommendation, restored.uiState.value.messages.last().recommendation)
        restored.close()
    }

    @Test fun failedInterpretationRetainsOriginalRecommendationForNextAlternative() = runTest {
        val memory = FakeMemory(); val engine = FakeEngine()
        val history = FakeHistory().apply { records.value = listOf(walk("a",37.5),walk("b",37.52)) }
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = { context }), backgroundScope)
        runCurrent(); chat.recommendWalk(); chat.uiState.first { !it.isGenerating }
        val first = chat.uiState.value.messages.last()
        chat.sendMessage("너무 멀어;;"); runCurrent()
        engine.done!!("{broken",0,1); runCurrent(); engine.done!!("{broken",0,1)
        chat.uiState.first { !it.isGenerating }
        assertTrue(chat.uiState.value.messages.last().preservesRecommendationContext)
        val failedTrace = chat.uiState.value.memoryInspector.lastQueryTrace
        assertEquals(2, failedTrace.size)
        assertTrue(failedTrace.all { !it.parsed && it.rawResult == "{broken" })
        assertTrue(failedTrace.last().stage.contains("재시도"))
        chat.sendMessage("다른 경로 추천해줘"); runCurrent()
        assertTrue(chat.uiState.value.memoryInspector.lastQueryTrace.isEmpty())
        assertTrue(engine.prompts.last().contains("hasRoute"))
        assertFalse(engine.prompts.last().contains("excludedRouteIds"))
        // Small models may copy the prompt's example evidence instead of the current input.
        engine.done!!("""{"type":"recommend"}""",1,1)
        runCurrent()
        engine.done!!("""{"domains":["ROUTE"],"action":"ALTERNATIVE","sentiment":"NONE","evidence":"다른 경로로 골라줘"}""",1,1)
        chat.uiState.first { !it.isGenerating }
        val next = chat.uiState.value.messages.last()
        assertNotEquals(first.routeHistoryId, next.routeHistoryId)
        assertEquals(first.id, next.recommendation!!.parentMessageId)
        assertEquals(5, memory.messages.size)
        val inspector = chat.uiState.value.memoryInspector
        assertEquals(2, inspector.lastQueryTrace.size)
        assertTrue(inspector.lastQueryTrace.all { it.parsed })
        assertTrue(inspector.lastQueryTrace.last().rawResult.contains("다른 경로로 골라줘"))
        assertEquals("다른 경로 추천해줘", inspector.lastExtractedSearchQuery!!.recommend.evidence)
        chat.close()
    }

    @Test fun acceptAcknowledgesWithoutRerankingAndUnrelatedTurnEndsContext() = runTest {
        val memory = FakeMemory(); val history = FakeHistory().apply { records.value = listOf(walk("a",37.5)) }
        var lookups = 0
        val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = { lookups++; context }), backgroundScope)
        runCurrent(); chat.recommendWalk(); chat.uiState.first { !it.isGenerating }
        chat.updateState { it.copy(messages = it.messages + listOf(ChatMessage("u", "딱 내 마음을 읽었네", true),ChatMessage("a", "",false))) }
        chat.completeRecommendation(emptyList(), "딱 내 마음을 읽었네", "u", "a", chat.currentConversationId,
            ExtractedSearchQuery(recommend = QueryRecommendation(evidence = "딱 내 마음을 읽었네", action = "FEEDBACK", sentiment = "POSITIVE")))
        assertEquals(1,lookups)
        assertEquals("POSITIVE",chat.uiState.value.messages.last().recommendation!!.sentiment)
        assertNull(chat.uiState.value.messages.last().routeHistoryId)
        chat.updateState { it.copy(messages = it.messages + listOf(ChatMessage(text = "일반 대화", isUser = false),ChatMessage(text = "다른 곳",isUser = true))) }
        assertNull(chat.previousRecommendation())
        chat.close()
    }

    @Test fun musicAlternativesExcludeDuplicateTitlesAndReportExhaustion() = runTest {
        val memory = FakeMemory(); val history = FakeHistory().apply { records.value = listOf(walk("r",37.5)) }
        val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = {1L}, recommendationContext = {context},
            recommendationMusic = { (1..4).map { MusicObservation("r", "s$it", "곡$it", "가수", 1) } + MusicObservation("r","dup","곡1","가수",1) }), backgroundScope)
        runCurrent()
        suspend fun turn(id: String, action: String) {
            chat.updateState { it.copy(messages = it.messages + listOf(ChatMessage("u$id","다른 곡",true),ChatMessage("a$id","",false))) }
            chat.completeRecommendation(listOf("MUSIC"), "다른 곡", "u$id", "a$id", chat.currentConversationId,
                ExtractedSearchQuery(recommend = QueryRecommendation(listOf("MUSIC"),"다른 곡",action, if (action == "FEEDBACK") "NEGATIVE" else "NONE")))
        }
        turn("1","NEW"); val first = chat.uiState.value.messages.last().recommendation!!.songKeys
        turn("2","ALTERNATIVE"); val second = chat.uiState.value.messages.last().recommendation!!.songKeys
        assertEquals(1, second.size); assertTrue(first.intersect(second.toSet()).isEmpty())
        turn("3","FEEDBACK"); assertTrue(chat.uiState.value.messages.last().text.contains("다른 노래 기록이 없어"))
        chat.close()
    }
}
