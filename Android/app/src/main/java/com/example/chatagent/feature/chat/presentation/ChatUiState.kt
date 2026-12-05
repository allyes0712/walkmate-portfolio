package com.example.chatagent.feature.chat.presentation

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.memory.application.GraphRebuildSnapshot
import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.EpisodeSummarySnapshot
import com.example.chatagent.feature.memory.domain.MemoryQueueStats
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.domain.MessageContextLinkSnapshot
import com.example.chatagent.feature.memory.domain.PendingExtractionSnapshot
import com.example.chatagent.feature.memory.domain.ProfileEntrySnapshot
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.ai.runtime.EngineStatus
import java.io.File

data class ChatUiState(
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
    val memoryInspector: MemoryInspectorUiState = MemoryInspectorUiState(),
    val historySearchMode: HistorySearchMode = HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID,
    val embeddingFallbackEnabled: Boolean = true,
    val notice: String? = null
)

data class MemoryInspectorUiState(
    val conversationId: String = "",
    val context: ConversationContext = ConversationContext(),
    val pending: List<PendingExtractionSnapshot> = emptyList(),
    val queueStats: MemoryQueueStats = MemoryQueueStats(),
    val claims: List<AtomicClaimSnapshot> = emptyList(),
    val fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList(),
    val graphClaims: List<AtomicClaimSnapshot> = emptyList(),
    val graphAssignments: List<MemoryTopicAssignmentSnapshot> = emptyList(),
    val graphAliases: List<MemoryTopicAliasEntity> = emptyList(),
    val graphRelations: List<MemoryClaimRelationEntity> = emptyList(),
    val profileEntries: List<ProfileEntrySnapshot> = emptyList(),
    val summaries: List<EpisodeSummarySnapshot> = emptyList(),
    val contextLinks: List<MessageContextLinkSnapshot> = emptyList(),
    val isLoading: Boolean = false,
    val lastProcessResult: String? = null,
    val isProfileReclassifying: Boolean = false,
    val lastProfileReclassificationResult: String? = null,
    val isTopicReclassifying: Boolean = false,
    val lastTopicReclassificationResult: String? = null,
    val lastGraphCleaningResult: String? = null,
    val lastGraphRebuildResult: String? = null,
    val isGraphRebuilding: Boolean = false,
    val graphBeforeRebuild: GraphRebuildSnapshot? = null,
    val graphAfterRebuild: GraphRebuildSnapshot? = null,
    val graphRebuildClassificationTrace: String? = null,
    val isProfileCleaning: Boolean = false,
    val lastProfileCleaningResult: String? = null,
    val processorStatus: MemoryProcessorStatus = MemoryProcessorStatus.Idle,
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
) {
    val pendingCount: Int get() = queueStats.pending
    val processingCount: Int get() = queueStats.processing
    val doneCount: Int get() = queueStats.done
    val failedCount: Int get() = queueStats.failed
}

internal fun com.example.chatagent.feature.chat.application.ChatState.toUiState(memory: com.example.chatagent.feature.memory.application.MemoryState = com.example.chatagent.feature.memory.application.MemoryState()) = ChatUiState(
    messages = messages,
    isGenerating = isGenerating,
    status = status,
    availableModels = availableModels,
    activeModelFile = activeModelFile,
    extractionModelFile = extractionModelFile,
    queryExtractorModelFile = queryExtractorModelFile,
    toolCallingModelFile = toolCallingModelFile,
    projectorFile = projectorFile,
    embeddingModelFile = embeddingModelFile,
    downloadProgress = downloadProgress,
    isDeletingModel = isDeletingModel,
    isMemoryProcessing = memory.isMemoryProcessing,
    historyEnabled = historyEnabled,
    historyRecordCount = historyRecordCount,
    historyRecords = historyRecords,
    selectedHistoryId = selectedHistoryId,
    showExtendedCandidateCards = showExtendedCandidateCards,
    isSavingMemo = isSavingMemo,
    memoryInspector = memoryInspector.toUiState(memory.memoryInspector),
    historySearchMode = historySearchMode,
    embeddingFallbackEnabled = embeddingFallbackEnabled,
    notice = notice
)

private fun com.example.chatagent.feature.chat.application.ChatDiagnosticsState.toUiState(memory: com.example.chatagent.feature.memory.application.MemoryManagementState) = MemoryInspectorUiState(
    conversationId = conversationId,
    context = context,
    pending = memory.pending,
    queueStats = memory.queueStats,
    claims = memory.claims,
    fieldRecords = memory.fieldRecords,
    graphClaims = memory.graphClaims,
    graphAssignments = memory.graphAssignments,
    graphAliases = memory.graphAliases,
    graphRelations = memory.graphRelations,
    profileEntries = memory.profileEntries,
    summaries = memory.summaries,
    contextLinks = memory.contextLinks,
    isLoading = memory.isLoading,
    lastProcessResult = memory.lastProcessResult,
    isProfileReclassifying = memory.isProfileReclassifying,
    lastProfileReclassificationResult = memory.lastProfileReclassificationResult,
    isTopicReclassifying = memory.isTopicReclassifying,
    lastTopicReclassificationResult = memory.lastTopicReclassificationResult,
    lastGraphCleaningResult = memory.lastGraphCleaningResult,
    lastGraphRebuildResult = memory.lastGraphRebuildResult,
    isGraphRebuilding = memory.isGraphRebuilding,
    graphBeforeRebuild = memory.graphBeforeRebuild,
    graphAfterRebuild = memory.graphAfterRebuild,
    graphRebuildClassificationTrace = memory.graphRebuildClassificationTrace,
    isProfileCleaning = memory.isProfileCleaning,
    lastProfileCleaningResult = memory.lastProfileCleaningResult,
    processorStatus = memory.processorStatus,
    lastQueryText = lastQueryText,
    lastQueryPrompt = lastQueryPrompt,
    lastQueryRawResult = lastQueryRawResult,
    lastQueryTrace = lastQueryTrace,
    lastExtractedSearchQuery = lastExtractedSearchQuery,
    lastTemporalEvidence = lastTemporalEvidence,
    lastTemporalLexical = lastTemporalLexical,
    lastTemporalConditions = lastTemporalConditions,
    lastTemporalClassifications = lastTemporalClassifications,
    lastTemporalSemanticEvidence = lastTemporalSemanticEvidence,
    lastTemporalResolved = lastTemporalResolved,
    lastTemporalPrompt = lastTemporalPrompt,
    lastTemporalRawResult = lastTemporalRawResult,
    lastQueryStatus = lastQueryStatus,
    retrievedHistoryIds = retrievedHistoryIds,
    lastContextPreview = lastContextPreview,
    lastInjectedProfile = lastInjectedProfile,
    lastMemorySearchDebug = lastMemorySearchDebug,
    lastInjectedProfileSource = lastInjectedProfileSource,
    embeddingBusy = embeddingBusy,
    embeddingModelName = embeddingModelName,
    embeddingLoadMs = embeddingLoadMs,
    embeddingMs = embeddingMs,
    embeddingUnloadMs = embeddingUnloadMs,
    embeddingDimension = embeddingDimension,
    embeddingError = embeddingError,
    embeddingIndexing = embeddingIndexing,
    embeddingIndexedCount = embeddingIndexedCount,
    lastSemanticResults = lastSemanticResults,
    lastHybridCandidates = lastHybridCandidates,
    lastEmbeddingSearchAttempted = lastEmbeddingSearchAttempted,
    lastTemporalSqlApplied = lastTemporalSqlApplied,
    lastTemporalSqlCandidateCount = lastTemporalSqlCandidateCount,
    lastTemporalSqlQuery = lastTemporalSqlQuery,
    lastTemporalSqlResultIds = lastTemporalSqlResultIds,
    lastTemporalCandidateSource = lastTemporalCandidateSource,
    lastSqlMatched = lastSqlMatched,
    lastFieldSqlMatches = lastFieldSqlMatches,
    lastRequestExecution = lastRequestExecution,
    lastRequestMatchedIds = lastRequestMatchedIds
)
