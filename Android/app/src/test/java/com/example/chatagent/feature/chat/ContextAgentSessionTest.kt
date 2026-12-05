package com.example.chatagent.feature.chat

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.application.*
import com.example.chatagent.feature.chat.agent.ContextAgentPlan
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ContextAgentSessionTest {
    private fun plan(history: String = "keep", update: String = "none", evidence: String = "") =
        """{"tool":"manage_context","arguments":{"history":"$history","profile":"clear","update":"$update","evidence":"$evidence"}}"""

    @Test fun memoryEvidenceMustComeFromCurrentUser() {
        assertNull(ContextAgentPlan.parse(plan(update="extract", evidence="재즈 좋아해"), "응"))
        assertNull(ContextAgentPlan.parse(plan(update="extract"), "재즈 좋아해"))
        assertNotNull(ContextAgentPlan.parse(plan(update="extract", evidence="재즈 좋아해"), "난 재즈 좋아해"))
    }

    @Test fun keepCannotBeOverriddenByRequestClassifierAndNoneDoesNotQueue() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.CONTEXT_AGENT)
        chat.conversationContext = ConversationContext(activeHistoryIds = listOf("old"))
        chat.sendMessage("그랬구나")
        runCurrent()
        engine.done!!(plan(), 1, 1)
        runCurrent()
        engine.done!!("""{"tool":"continue_conversation","context":"clear","arguments":{}}""", 1, 1)
        runCurrent()
        assertEquals(listOf("old"), chat.conversationContext.activeHistoryIds)
        assertEquals(0, memory.queued)
        assertNull(chat.contextAgentProfile?.context)
        engine.done!!("응", 1, 1)
        runCurrent()
        assertFalse(chat.uiState.value.isGenerating)
        chat.close()
    }

    @Test fun searchDecisionOverridesConversationBypass() = runTest {
        val engine = FakeEngine()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), FakeMemory(), FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L },
            computationDispatcher = StandardTestDispatcher(testScheduler)), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.CONTEXT_AGENT)
        chat.sendMessage("어제 산책 찾아줘")
        runCurrent()
        engine.done!!(plan("search"), 1, 1)
        runCurrent()
        engine.done!!("""{"tool":"continue_conversation","context":"keep","arguments":{}}""", 1, 1)
        runCurrent()
        assertEquals("retrieve", chat.uiState.value.memoryInspector.lastExtractedSearchQuery?.request?.type)
        assertFalse(chat.uiState.value.memoryInspector.lastRequestExecution.contains("QEXTRACTOR_CONVERSATION"))
        chat.close()
    }

    @Test fun clearDisconnectsHistoryAndExtractionQueuesOriginalMessageOnce() = runTest {
        val engine = FakeEngine()
        val memory = FakeMemory()
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), FakeHistory(), memory, FakeProcessor(),
            AiTaskGate(), FakeModels(), FakeTelemetry, elapsedMillis = { 1L }), backgroundScope)
        runCurrent()
        chat.setHistorySearchMode(HistorySearchMode.CONTEXT_AGENT)
        chat.conversationContext = ConversationContext(activeHistoryIds = listOf("old"))
        chat.sendMessage("난 재즈 좋아해")
        runCurrent()
        engine.done!!(plan("clear", "extract", "재즈 좋아해"), 1, 1)
        runCurrent()
        assertTrue(chat.conversationContext.activeHistoryIds.isEmpty())
        engine.done!!("""{"tool":"continue_conversation","context":"keep","arguments":{}}""", 1, 1)
        runCurrent()
        engine.done!!("기억해둘게", 1, 1)
        runCurrent()
        assertEquals(1, memory.queued)
        assertTrue(memory.messages.any { it.role == "user" && it.text == "난 재즈 좋아해" })
        chat.close()
    }
}
