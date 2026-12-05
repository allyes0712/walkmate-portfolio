package com.example.chatagent.feature.memory.application

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.memory.data.MemoryStore

import com.example.chatagent.feature.memory.extraction.MemoryBatchProcessor
import com.example.chatagent.feature.memory.extraction.MemoryProcessingCoordinator
import com.example.chatagent.capability.ai.model.AiModelStore
import com.example.chatagent.platform.ai.runtime.InferenceEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Application-owned work. Closing a chat or management screen never cancels accepted work. */
class MemoryRuntime(
    internal val aiMemoryRepository: MemoryStore,
    internal val historyRecords: () -> List<com.example.chatagent.feature.history.domain.HistoryItem>,
    internal val models: AiModelStore,
    internal val engineManager: InferenceEngine,
    processor: MemoryBatchProcessor,
    internal val gate: AiTaskGate,
    private val scope: CoroutineScope,
    internal val epochMillis: () -> Long = System::currentTimeMillis
) {
    internal val memoryProcessingCoordinator = MemoryProcessingCoordinator(processor)
    internal val memoryInspectorCoordinator = MemoryInspectorCoordinator(aiMemoryRepository)
    internal var inspectionContext = MemoryInspectionScope()
    private val state = MutableStateFlow(MemoryState())
    val uiState = state.asStateFlow()
    internal fun updateState(transform: (MemoryState) -> MemoryState) = state.update(transform)

    init {
        scope.launch {
            processor.status.collect { status ->
                updateState { it.copy(memoryInspector = it.memoryInspector.copy(processorStatus = status)) }
            }
        }
        launchOperation {
            // Only once per application runtime, never while another chat is still processing.
            aiMemoryRepository.recoverStaleProcessing(0)
            refreshMemoryInspector()
        }
    }

    internal fun launchOperation(block: suspend MemoryRuntime.() -> Unit): Job = scope.launch {
        try {
            gate.run { block() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProcessResult = error.message ?: "메모리 작업을 완료하지 못했습니다.")) }
        }
    }

    fun deleteExtractedMemory() = launchOperation {
        aiMemoryRepository.deleteAllExtractedMemory()
        updateState { it.copy(memoryInspector = MemoryManagementState(lastProcessResult = "저장된 메모리와 메모리 작업 대기열을 비웠습니다.")) }
        refreshMemoryInspector()
    }

    internal fun queueConversationSummary(conversationId: String, historyId: String, lastMessageId: String) = launchOperation {
        enqueueConversationSummary(conversationId, historyId, lastMessageId)
        refreshMemoryInspector()
    }

    internal fun summarizeConversation(
        conversationId: String,
        historyId: String,
        lastMessageId: String,
        onComplete: (ConversationSummaryReport) -> Unit
    ) = launchOperation {
        updateState { it.copy(isMemoryProcessing = true) }
        var report = ConversationSummaryReport(0, 0, 1)
        try {
            val sourceId = enqueueConversationSummary(conversationId, historyId, lastMessageId)
            if (sourceId != null) report = processPendingConversationSummaries(sourceMessageId = sourceId)
        } finally {
            updateState { it.copy(isMemoryProcessing = false,
                memoryInspector = it.memoryInspector.copy(lastProcessResult = report.message)) }
            onComplete(report)
            refreshMemoryInspector()
        }
    }

    internal suspend fun enqueueConversationSummary(conversationId: String, historyId: String, lastMessageId: String): String? {
        val messages = aiMemoryRepository.getMessages(conversationId)
        if (messages.none { it.id == lastMessageId && it.role == "user" }) return null
        // Include the answer belonging to this user message, but never a later turn.
        val sourceMessageId = "summary:$conversationId:$historyId:$lastMessageId"
        aiMemoryRepository.enqueuePendingExtraction(conversationId, sourceMessageId, historyId, "conversation_summary")
        return sourceMessageId
    }

    internal companion object { const val AUTOMATIC_BATCH_SIZE = 20 }
}
