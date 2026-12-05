package com.example.chatagent.feature.chat.presentation

import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatagent.feature.chat.application.ChatSession
import com.example.chatagent.feature.chat.application.clearConversationModel
import com.example.chatagent.feature.chat.application.clearEmbeddingModel
import com.example.chatagent.feature.chat.application.clearExtractionModel
import com.example.chatagent.feature.chat.application.clearMessages
import com.example.chatagent.feature.chat.application.clearQueryExtractorModel
import com.example.chatagent.feature.chat.application.clearToolCallingModel
import com.example.chatagent.feature.chat.application.confirmHistoryCandidate
import com.example.chatagent.feature.chat.application.consumeNotice
import com.example.chatagent.feature.chat.application.deleteModel
import com.example.chatagent.feature.chat.application.deleteStoredConversations
import com.example.chatagent.feature.chat.application.loadEmbeddingModelFromUri
import com.example.chatagent.feature.chat.application.loadExtractionModelFromUri
import com.example.chatagent.feature.chat.application.importProjector
import com.example.chatagent.feature.chat.application.loadModel
import com.example.chatagent.feature.chat.application.loadModelFromUri
import com.example.chatagent.feature.chat.application.loadModelFromPath
import com.example.chatagent.feature.chat.application.loadQueryExtractorModelFromUri
import com.example.chatagent.feature.chat.application.loadToolCallingModelFromUri
import com.example.chatagent.feature.chat.application.onConversationActivity
import com.example.chatagent.feature.chat.application.queueConversationSummaryOnExit
import com.example.chatagent.feature.chat.application.prepareForWalk
import com.example.chatagent.feature.chat.application.rebuildAllHistoryEmbeddings
import com.example.chatagent.feature.chat.application.refreshMemoryInspector
import com.example.chatagent.feature.chat.application.runEmbeddingSmokeTest
import com.example.chatagent.feature.chat.application.runSemanticHistorySearch
import com.example.chatagent.feature.chat.application.scanAndAutoLoadModel
import com.example.chatagent.feature.chat.application.selectEmbeddingModel
import com.example.chatagent.feature.chat.application.selectExtractionModel
import com.example.chatagent.feature.chat.application.selectHistory
import com.example.chatagent.feature.chat.application.selectQueryExtractorModel
import com.example.chatagent.feature.chat.application.selectToolCallingModel
import com.example.chatagent.feature.chat.application.sendMessage
import com.example.chatagent.feature.chat.application.recommendWalk
import com.example.chatagent.feature.chat.application.setEmbeddingFallbackEnabled
import com.example.chatagent.feature.chat.application.setHistoryEnabled
import com.example.chatagent.feature.chat.application.setHistorySearchMode
import com.example.chatagent.feature.chat.application.stopGeneration
import com.example.chatagent.feature.chat.application.summarizeConversationToMemo
import com.example.chatagent.feature.chat.application.unloadEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import android.net.Uri
import java.io.File
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Activity-scoped UI adapter. */
class ChatViewModel(createSession: (kotlinx.coroutines.CoroutineScope) -> ChatSession) : ViewModel() {
    private val session = createSession(viewModelScope)
    val memoryRuntime get() = session.memoryRuntime
    val uiState = combine(session.uiState, memoryRuntime.uiState) { chat, memory -> chat.toUiState(memory) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, session.uiState.value.toUiState(memoryRuntime.uiState.value))

    fun importProjector(uri: Uri) = session.importProjector(uri)

    fun scanAndAutoLoadModel() = session.scanAndAutoLoadModel()
    fun loadModel(file: File, showNotice: Boolean = true) = session.loadModel(file, showNotice)
    fun loadModelFromPath(path: String) = session.loadModelFromPath(path)
    fun selectExtractionModel(file: File) = session.selectExtractionModel(file)
    fun selectQueryExtractorModel(file: File) = session.selectQueryExtractorModel(file)
    fun selectToolCallingModel(file: File) = session.selectToolCallingModel(file)
    fun clearQueryExtractorModel() = session.clearQueryExtractorModel()
    fun clearToolCallingModel() = session.clearToolCallingModel()
    fun clearConversationModel() = session.clearConversationModel()
    fun clearExtractionModel() = session.clearExtractionModel()
    fun selectEmbeddingModel(file: File) = session.selectEmbeddingModel(file)
    fun clearEmbeddingModel() = session.clearEmbeddingModel()
    fun deleteModel(file: File) = session.deleteModel(file)
    fun loadModelFromUri(uri: Uri, displayName: String) = session.loadModelFromUri(uri, displayName)
    fun loadEmbeddingModelFromUri(uri: Uri, displayName: String) = session.loadEmbeddingModelFromUri(uri, displayName)
    fun loadQueryExtractorModelFromUri(uri: Uri, displayName: String) = session.loadQueryExtractorModelFromUri(uri, displayName)
    fun loadToolCallingModelFromUri(uri: Uri, displayName: String) = session.loadToolCallingModelFromUri(uri, displayName)
    fun loadExtractionModelFromUri(uri: Uri, displayName: String) = session.loadExtractionModelFromUri(uri, displayName)
    fun sendMessage(text: String, photoUri: String? = null): Boolean = session.sendMessage(text, photoUri = photoUri)
    fun sendHomeMessage(text: String): Boolean = session.sendMessage(text)
    fun recommendWalk() = session.recommendWalk()
    suspend fun prepareForWalk() = session.prepareForWalk()
    fun onConversationActivity() = session.onConversationActivity()
    fun linkPhoto(historyId: String, uri: String) {
        viewModelScope.launch {
            try {
                session.historyRepository.linkPhoto(historyId, uri)
                session.updateState { it.copy(notice = "기록에 사진을 연결했습니다.") }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                session.updateState { it.copy(notice = failure.message ?: "사진을 연결하지 못했습니다.") }
            }
        }
    }
    fun selectHistory(recordId: String?) = session.selectHistory(recordId)
    fun summarizeConversationToMemo() = session.summarizeConversationToMemo()
    fun queueConversationSummaryOnExit() = session.queueConversationSummaryOnExit()
    fun stopGeneration() = session.stopGeneration()
    fun clearMessages() = session.clearMessages()
    fun deleteStoredConversations() = session.deleteStoredConversations()
    fun confirmHistoryCandidate(historyId: String) = session.confirmHistoryCandidate(historyId)
    fun setHistoryEnabled(enabled: Boolean) = session.setHistoryEnabled(enabled)
    fun setHistorySearchMode(mode: HistorySearchMode) = session.setHistorySearchMode(mode)
    fun setEmbeddingFallbackEnabled(enabled: Boolean) = session.setEmbeddingFallbackEnabled(enabled)
    fun consumeNotice() = session.consumeNotice()
    fun refreshMemoryInspector() = session.refreshMemoryInspector()
    fun runEmbeddingSmokeTest() = session.runEmbeddingSmokeTest()
    fun unloadEmbeddingModel() = session.unloadEmbeddingModel()
    fun rebuildAllHistoryEmbeddings() = session.rebuildAllHistoryEmbeddings()
    fun runSemanticHistorySearch() = session.runSemanticHistorySearch()

    override fun onCleared() { session.close() }
}
