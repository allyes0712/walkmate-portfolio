package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.ai.runtime.EngineStatus
import java.io.File

data class ChatState(
    val messages: List<ChatMessage> = listOf(
        ChatMessage(
            text = CharacterMessages.DEFAULT.conversation.greeting,
            isUser = false
        )
    ),
    val isGenerating: Boolean = false,
    val status: EngineStatus = EngineStatus.Unloaded,
    val availableModels: List<File> = emptyList(),
    val activeModelFile: File? = null,
    val extractionModelFile: File? = null,
    val queryExtractorModelFile: File? = null,
    val toolCallingModelFile: File? = null,
    val projectorFile: File? = null,
    val embeddingModelFile: File? = null,
    val downloadProgress: Float? = null,
    val isDeletingModel: Boolean = false,
    val isMemoryProcessing: Boolean = false,
    val historyEnabled: Boolean = true,
    val historyRecordCount: Int = 0,
    val historyRecords: List<HistoryItem> = emptyList(),
    val selectedHistoryId: String? = null,
    val showExtendedCandidateCards: Boolean = false,
    val isSavingMemo: Boolean = false,
    val memoryInspector: ChatDiagnosticsState = ChatDiagnosticsState(),
    val historySearchMode: HistorySearchMode = HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID,
    val embeddingFallbackEnabled: Boolean = true,
    val notice: String? = null
)

data class ChatDiagnosticsState(
    val conversationId: String = "",
    val context: ConversationContext = ConversationContext(),
    val lastQueryText: String = "",
    val lastQueryPrompt: String = "",
    val lastQueryRawResult: String = "",
    val lastQueryTrace: List<com.example.chatagent.feature.chat.retrieval.query.QueryExtractionTrace> = emptyList(),
    val lastExtractedSearchQuery: ExtractedSearchQuery? = null,
    val lastTemporalEvidence: String = "",
    val lastTemporalLexical: String = "",
    val lastTemporalConditions: String = "",
    val lastTemporalClassifications: String = "",
    val lastTemporalSemanticEvidence: String = "",
    val lastTemporalResolved: String = "",
    val lastTemporalPrompt: String = "",
    val lastTemporalRawResult: String = "",
    val lastQueryStatus: String = "-",
    val retrievedHistoryIds: List<String> = emptyList(),
    val lastContextPreview: String = "",
    val lastInjectedProfile: String = "",
    val lastMemorySearchDebug: String = "",
    val lastInjectedProfileSource: String = "",
    val embeddingBusy: Boolean = false,
    val embeddingModelName: String = "",
    val embeddingLoadMs: Long? = null,
    val embeddingMs: Long? = null,
    val embeddingUnloadMs: Long? = null,
    val embeddingDimension: Int? = null,
    val embeddingError: String? = null,
    val embeddingIndexing: Boolean = false,
    val embeddingIndexedCount: Int = 0,
    val lastSemanticResults: List<HybridHistorySearchResult> = emptyList(),
    val lastHybridCandidates: List<ScoredHistoryCandidate> = emptyList(),
    val lastEmbeddingSearchAttempted: Boolean = false,
    val lastTemporalSqlApplied: Boolean? = null,
    val lastTemporalSqlCandidateCount: Int? = null,
    val lastTemporalSqlQuery: String = "",
    val lastTemporalSqlResultIds: List<String> = emptyList(),
    val lastTemporalCandidateSource: String = "",
    val lastSqlMatched: Boolean? = null,
    val lastFieldSqlMatches: List<String> = emptyList(),
    val lastRequestExecution: String = "",
    val lastRequestMatchedIds: List<String> = emptyList()
)
