package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.recommendWalk
import com.example.chatagent.feature.chat.application.stopGeneration

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.MusicObservation
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRecommendationTest {
    private fun session(scope: CoroutineScope, memory: FakeMemory, context: suspend () -> RecommendationContext) =
        ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), FakeHistory(), memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, recommendationContext = context), scope)

    @Test fun recordedRouteAndSongAreSavedAndBecomeFollowUpContext() = runTest {
        val memory = FakeMemory()
        val history = FakeHistory().apply {
            records.value = listOf(HistoryItem(
                id = "walk-source", timestamp = 1_000L, isWalkRecord = true,
                locationAddress = "기록된 산책길", weather = "맑음", temperature = 26f,
                note = "그늘에서 잠깐 쉬었다.", walkDistanceMeters = 900f,
                routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.508, 127.0))
            ))
        }
        var requestedIds: List<String> = emptyList()
        val chat = ChatSession(ChatDependencies(FakeEngine(), FakeEmbedding(), history, memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            recommendationContext = { RecommendationContext(2_000L, 37.5, 127.0, "맑음", 22f) },
            recommendationMusic = { ids ->
                requestedIds = ids
                listOf(MusicObservation("walk-source", "song", "실제로 들은 곡", "가수", 3))
            }), backgroundScope)
        runCurrent()
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        assertEquals(listOf("walk-source"), requestedIds)
        val answer = memory.messages.last().text
        assertTrue(answer.contains("22.0°C"))
        assertTrue(answer.contains("26.0°C"))
        assertTrue(answer.contains("실제로 들은 곡"))
        assertTrue(answer.contains("3회 관측"))
        assertTrue(answer.contains("그늘에서 잠깐 쉬었다."))
        assertEquals(answer, chat.uiState.value.messages.last().text)
        assertEquals("walk-source", chat.uiState.value.messages.last().routeHistoryId)
        assertEquals("walk-source", memory.contextLinks.single { it.linkType == "recommendation_route" }.historyId)
        assertEquals("walk-source", chat.uiState.value.selectedHistoryId)
        assertEquals(listOf("walk-source"), chat.conversationContext.activeHistoryIds)
        assertEquals(HistoryFocusStatus.CONFIRMED, chat.conversationContext.focusStatus)
        assertEquals(0, memory.queued)
        chat.close()
    }

    @Test fun restoredRouteAttachmentsStayWithTheirOwnMessageNotActiveHistory() = runTest {
        val memory = FakeMemory().apply {
            latest = com.example.chatagent.feature.chat.data.db.ConversationEntity("c", 1L, null, "different-history")
            messages += com.example.chatagent.feature.chat.data.db.ChatMessageEntity("route-answer", "c", "assistant", "추천", 1L)
            messages += com.example.chatagent.feature.chat.data.db.ChatMessageEntity("ordinary-answer", "c", "assistant", "일반 대화", 2L)
            saveContextLinks("route-answer", listOf(com.example.chatagent.feature.chat.context.HistoryContextLink("original-route", "recommendation_route", 1f)))
            saveContextLinks("ordinary-answer", listOf(com.example.chatagent.feature.chat.context.HistoryContextLink("different-history", "active", 1f)))
        }
        val chat = session(backgroundScope, memory) { RecommendationContext(2L) }
        runCurrent()
        assertEquals("original-route", chat.uiState.value.messages.first().routeHistoryId)
        assertNull(chat.uiState.value.messages.last().routeHistoryId)
        chat.close()
    }

    @Test fun contextFailureReleasesBusyStateAndAllowsRetry() = runTest {
        val memory = FakeMemory()
        var fail = true
        val chat = session(backgroundScope, memory) {
            if (fail) error("lookup failed")
            RecommendationContext(1L)
        }
        runCurrent()
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        assertTrue(chat.uiState.value.messages.last().text.contains("완료하지 못했어요"))
        assertEquals("user", memory.messages.single().role)
        fail = false
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        assertEquals(3, memory.messages.size)
        assertTrue(memory.messages.last().text.contains("추천할 산책 경로가 아직 없어"))
        chat.close()
    }

    @Test fun recommendationWorksWithoutModelAndPersistsEmptyHistoryResponse() = runTest {
        val memory = FakeMemory()
        val chat = session(backgroundScope, memory) { RecommendationContext(1L) }
        runCurrent()
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        assertEquals(2, memory.messages.size)
        assertTrue(memory.messages.last().text.contains("추천할 산책 경로가 아직 없어"))
        assertFalse(chat.uiState.value.isGenerating)
        assertEquals(0, memory.queued)
        chat.close()
    }

    @Test fun repeatedTapAndCancellationPreserveRequestWithoutUnfinishedAnswer() = runTest {
        val memory = FakeMemory()
        val chat = session(backgroundScope, memory) { delay(60_000); RecommendationContext(1L) }
        runCurrent()
        chat.recommendWalk()
        chat.recommendWalk()
        runCurrent()
        assertEquals(1, chat.uiState.value.messages.count { it.isUser })
        chat.stopGeneration()
        runCurrent()
        assertEquals("user", memory.messages.single().role)
        assertFalse(chat.uiState.value.isGenerating)
        assertTrue(chat.uiState.value.messages.last().text.contains("취소"))
        chat.close()
    }
}
