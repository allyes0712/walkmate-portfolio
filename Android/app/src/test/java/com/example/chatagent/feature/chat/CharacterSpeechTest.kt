package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.clearMessages
import com.example.chatagent.feature.chat.application.completeRecommendation
import com.example.chatagent.feature.chat.application.recommendWalk

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.capability.character.domain.CharacterCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CharacterSpeechTest {
    @Test fun existingSessionReadsSelectedCharacterForResetAndFallbackRecommendation() = runTest {
        var selected = CharacterCatalog.resolve("rabbit").messages
        val memory = FakeMemory()
        val chat = ChatSession(ChatDependencies(
            FakeEngine(), FakeEmbedding(), FakeHistory(), memory, FakeProcessor(), AiTaskGate(),
            FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, characterMessages = { selected }
        ), backgroundScope)
        runCurrent()
        assertEquals(selected.conversation.greeting, chat.uiState.value.messages.first().text)

        selected = CharacterCatalog.resolve("guinea").messages.let { messages ->
            messages.copy(
                conversation = messages.conversation.copy(reset = "기니피그의 새 대화"),
                recommendation = messages.recommendation.copy(noRoute = "기니피그의 경로 없음")
            )
        }
        chat.clearMessages()
        runCurrent()
        assertEquals("기니피그의 새 대화", chat.uiState.value.messages.first().text)
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        assertTrue(memory.messages.last().text.contains("기니피그의 경로 없음"))
        chat.close()
    }

    @Test fun feedbackUsesCurrentCharacterWithoutGeneratingAnotherRecommendation() = runTest {
        var selected = CharacterCatalog.resolve("rabbit").messages
        val memory = FakeMemory()
        val chat = ChatSession(ChatDependencies(
            FakeEngine(), FakeEmbedding(), FakeHistory(), memory, FakeProcessor(), AiTaskGate(),
            FakeModels(), FakeTelemetry, elapsedMillis = { 1L }, characterMessages = { selected }
        ), backgroundScope)
        runCurrent()
        chat.recommendWalk()
        chat.uiState.first { !it.isGenerating }
        selected = CharacterCatalog.resolve("guinea").messages
        chat.updateState { state -> state.copy(messages = state.messages + listOf(
            com.example.chatagent.feature.chat.domain.ChatMessage("feedback-user", "좋아", true),
            com.example.chatagent.feature.chat.domain.ChatMessage("feedback-assistant", "", false)
        )) }
        chat.completeRecommendation(listOf("ROUTE"), "좋아", "feedback-user", "feedback-assistant",
            chat.currentConversationId,
            com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery(recommend =
                com.example.chatagent.feature.chat.retrieval.query.QueryRecommendation(
                    listOf("ROUTE"), "좋아", "ACCEPT", "POSITIVE"
                )))
        assertEquals(selected.recommendation.accepted, chat.uiState.value.messages.last().text)
        assertEquals(selected.recommendation.accepted, memory.messages.last().text)
        chat.close()
    }
}
