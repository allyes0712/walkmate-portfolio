package com.example.chatagent.feature.memory
import com.example.chatagent.feature.chat.application.ChatDependencies
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.queueConversationSummaryOnExit

import com.example.chatagent.feature.chat.FakeEmbedding
import com.example.chatagent.feature.chat.FakeEngine
import com.example.chatagent.feature.chat.FakeHistory
import com.example.chatagent.feature.chat.FakeMemory
import com.example.chatagent.feature.chat.FakeModels
import com.example.chatagent.feature.chat.FakeProcessor
import com.example.chatagent.feature.chat.FakeTelemetry
import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.data.db.*
import com.example.chatagent.feature.memory.data.db.*
import com.example.chatagent.platform.database.conversation.*

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.application.ConversationSummaryBoundary
import com.example.chatagent.feature.memory.application.MemoryRuntime
import com.example.chatagent.feature.memory.application.processPendingMemoryUpdates
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryRuntimeTest {
    @Test fun queuedSummarySurvivesChatCloseAndExcludesLaterTurns() = runTest {
        val engine = FakeEngine()
        val history = FakeHistory().apply { records.value = listOf(HistoryItem(id = "history")) }
        val memory = FakeMemory().apply {
            this.history = history
            latest = ConversationEntity("conversation", 1L, null, "history")
            messages += ChatMessageEntity("first", "conversation", "user", "original turn", 1L)
            messages += ChatMessageEntity("answer", "conversation", "assistant", "original answer", 2L)
        }
        val models = FakeModels().apply { conversationFile = File("summary.gguf") }
        val processor = FakeProcessor()
        val gate = AiTaskGate()
        val runtime = MemoryRuntime(memory, history::getAllRecords, models, engine, processor, gate, backgroundScope)
        val chat = ChatSession(ChatDependencies(engine, FakeEmbedding(), history, memory, processor,
            gate, models, FakeTelemetry, elapsedMillis = { 0 }, memoryRuntime = runtime), backgroundScope)
        runCurrent()
        chat.queueConversationSummaryOnExit()
        runCurrent()
        memory.messages += ChatMessageEntity("later", "conversation", "user", "must not leak", 3L)
        runtime.processPendingMemoryUpdates()
        runCurrent()
        assertTrue(engine.prompts.last().contains("original turn"))
        assertFalse(engine.prompts.last().contains("must not leak"))
        val stopsBeforeClose = engine.stops
        chat.close()
        runCurrent()
        assertEquals(stopsBeforeClose, engine.stops)
        engine.done!!("saved summary", 1, 1)
        runCurrent()
        assertTrue(history.records.value.single().note.contains("saved summary"))
        assertTrue(memory.pendingSummaries.isEmpty())
        assertEquals(1, processor.batches)
    }

    @Test fun memoryManagementRunsWithoutChatAndWaitsForSharedEngineGate() = runTest {
        val gate = AiTaskGate()
        val processor = FakeProcessor()
        val runtime = MemoryRuntime(FakeMemory(), FakeHistory()::getAllRecords, FakeModels(), FakeEngine(), processor, gate, backgroundScope)
        runCurrent()
        val release = CompletableDeferred<Unit>()
        val otherEngineUse = backgroundScope.launch { gate.run { release.await() } }
        runCurrent()
        runtime.processPendingMemoryUpdates()
        runCurrent()
        assertEquals(0, processor.batches)
        assertTrue(runtime.uiState.value.isMemoryProcessing)
        release.complete(Unit)
        otherEngineUse.join()
        runCurrent()
        assertEquals(1, processor.batches)
        assertFalse(runtime.uiState.value.isMemoryProcessing)
    }

    @Test fun legacySummaryUsesEnqueueTimestampInsteadOfLaterMessages() {
        val task = PendingExtractionEntity("id", "c", "summary:c", "h", "conversation_summary", "pending", 0, 2, 2, null)
        val messages = listOf(
            ChatMessageEntity("old", "c", "user", "old", 1),
            ChatMessageEntity("answer", "c", "assistant", "answer", 2),
            ChatMessageEntity("new", "c", "user", "new", 3))
        assertEquals(listOf("old", "answer"), ConversationSummaryBoundary.messages(task, messages).map { it.id })
    }

    @Test fun missingSummaryEndpointNeverFallsBackToWholeConversation() {
        val task = PendingExtractionEntity("id", "c", "summary:c:h:deleted", "h", "conversation_summary", "pending", 0, 1, 1, null)
        val messages = listOf(ChatMessageEntity("new", "c", "user", "unrelated", 2))
        assertTrue(runCatching { ConversationSummaryBoundary.messages(task, messages) }.isFailure)
    }
}
