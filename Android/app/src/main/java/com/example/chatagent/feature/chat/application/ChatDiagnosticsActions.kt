package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.memory.application.MemoryInspectionScope
import com.example.chatagent.feature.memory.application.refreshMemoryInspector
import kotlinx.coroutines.CancellationException
import com.example.chatagent.feature.chat.retrieval.embedding.LlamaTextEmbeddingModel

internal fun ChatSession.refreshMemoryInspector() {
    updateState { it.copy(memoryInspector = it.memoryInspector.copy(
        conversationId = currentConversationId, context = conversationContext)) }
    memoryRuntime.refreshMemoryInspector(MemoryInspectionScope(
        conversationContext.activeHistoryIds, conversationContext.candidateHistoryIds))
}

    /** Debug용 임베딩 smoke test: GGUF encoder를 로드하고 1회 벡터화 후 즉시 해제한다. */

internal fun ChatSession.runEmbeddingSmokeTest() {
    runEmbeddingDiagnostic {
        val started = dependencies.elapsedMillis()
        val dimension = embeddingEngineManager.embed("야시장에 들렀다가 산책했던 날").getOrThrow().size
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            embeddingMs = dependencies.elapsedMillis() - started, embeddingDimension = dimension)) }
    }
}

internal fun ChatSession.unloadEmbeddingModel() {
    if (uiState.value.isGenerating || uiState.value.isMemoryProcessing || dependencies.gate.isBusy) return
    launchOperation { embeddingEngineManager.unload() }
}

internal fun ChatSession.rebuildAllHistoryEmbeddings() {
    runEmbeddingDiagnostic(indexing = true) {
        historyRepository.rebuildAllHistoryEmbeddings(LlamaTextEmbeddingModel(embeddingEngineManager))
        val count = historyRepository.getStoredHistoryEmbeddings().size
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingIndexedCount = count)) }
    }
}

internal fun ChatSession.runSemanticHistorySearch() {
    val query = uiState.value.memoryInspector.lastQueryText.trim()
    if (query.isBlank()) return
    runEmbeddingDiagnostic {
        val results = historyRepository.searchHistorySemantically(query, LlamaTextEmbeddingModel(embeddingEngineManager), 5)
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastSemanticResults = results)) }
    }
}

private fun ChatSession.runEmbeddingDiagnostic(indexing: Boolean = false, block: suspend () -> Unit) {
    if (uiState.value.isGenerating || uiState.value.isMemoryProcessing ||
        uiState.value.memoryInspector.embeddingBusy || dependencies.gate.isBusy) return
    val model = models.getEmbeddingModelFile() ?: run {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingError = "임베딩 모델을 먼저 선택하세요.")) }
        return
    }
    updateState { it.copy(memoryInspector = it.memoryInspector.copy(
        embeddingBusy = true, embeddingIndexing = indexing, embeddingIndexedCount = 0,
        embeddingError = null, embeddingModelName = model.name, embeddingLoadMs = null,
        embeddingUnloadMs = null, embeddingMs = null, embeddingDimension = null)) }
    launchOperation {
        try {
            val started = dependencies.elapsedMillis()
            var workFinished = started
            modelSwitchCoordinator.withEmbeddingModel(uiState.value.activeModelFile, model) {
                updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingLoadMs = dependencies.elapsedMillis() - started)) }
                block()
                workFinished = dependencies.elapsedMillis()
            }
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingUnloadMs = dependencies.elapsedMillis() - workFinished)) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingError = error.message)) }
        } finally {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = false, embeddingIndexing = false)) }
        }
    }
}
