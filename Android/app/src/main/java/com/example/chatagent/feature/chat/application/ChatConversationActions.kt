package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.music.MediaCanonicalizer
import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.memory.retrieval.RelevantMemory
import com.example.chatagent.feature.memory.retrieval.RelevantMemoryRetriever
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.feature.chat.prompt.ResolvedHistoryAnswerBuilder
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import kotlinx.coroutines.flow.update

internal fun ChatSession.restoreLatestConversationOrCreate() {
        launchOperation {
            val latestConversation = aiMemoryRepository.getLatestConversationWithMessages()
            if (latestConversation == null) {
                aiMemoryRepository.ensureConversation(currentConversationId)
                return@launchOperation
            }

            val storedMessages = aiMemoryRepository.getMessages(latestConversation.id)
            val routeLinks = aiMemoryRepository.getRecommendationRouteLinks(storedMessages.filter { it.role == "assistant" }.map { it.id })
                .groupBy { it.messageId }
            val recommendationEvents = aiMemoryRepository.getRecommendationEvents(storedMessages.map { it.id })
            val restoredMessages = storedMessages.mapNotNull { entity ->
                entity.toChatMessageOrNull()?.let { message ->
                    message.copy(routeHistoryId = if (message.isUser) null else
                        routeLinks[message.id]?.firstOrNull()?.historyId,
                        recommendation = if (message.isUser) null else recommendationEvents[message.id]?.let {
                            com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot.decode(it)
                        })
                }
            }

            if (restoredMessages.isEmpty()) {
                aiMemoryRepository.ensureConversation(currentConversationId)
                return@launchOperation
            }

            currentConversationId = latestConversation.id
            manuallySelectedHistoryId = null
            val lastUserMessage = storedMessages.lastOrNull { it.role == "user" }
            val activeEntities = lastUserMessage?.let { aiMemoryRepository.getMessageEntityLinks(it.id) }.orEmpty()
            conversationContext = ConversationContext(
                activeHistoryIds = latestConversation.activeHistoryId?.let { listOf(it) } ?: emptyList(),
                activeEntities = activeEntities
            )
            val pendingSelection = aiMemoryRepository.getPendingHistorySelection(latestConversation.id)
            if (pendingSelection != null) {
                val candidateIds = pendingSelection.candidateHistoryIds
                    .split(",")
                    .filter { it.isNotBlank() }
                conversationContext = ConversationContext(
                    candidateHistoryIds = candidateIds,
                    focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CANDIDATE,
                    activeEntities = activeEntities
                )
                pendingCandidateSelection = ChatSession.PendingCandidateSelection(
                    sourceMessageId = pendingSelection.sourceMessageId,
                    assistantMessageId = pendingSelection.assistantMessageId,
                    userText = pendingSelection.userText,
                    conversationId = pendingSelection.conversationId
                )
            }
            updateState { state ->
                state.copy(
                    messages = restoredMessages.map { message ->
                        message.copy(isHistorySelectionPrompt = message.id == pendingSelection?.assistantMessageId)
                    },
                    showExtendedCandidateCards = pendingSelection?.candidateHistoryIds
                        ?.split(",")?.count { it.isNotBlank() }?.let { it >= 4 } == true,
                    selectedHistoryId = if (pendingSelection == null) latestConversation.activeHistoryId else null,
                    historyEnabled = true
                )
            }
        }
    }

internal fun ChatSession.selectHistory(recordId: String?): Boolean {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return false
        queueConversationSummaryOnExit()
        cancelIdleMemoryProcessing()
        turns.cancel()
        pendingCandidateSelection = null
        val endedConversationId = currentConversationId
        launchOperation {
            aiMemoryRepository.deletePendingHistorySelection(endedConversationId)
            refreshMemoryInspector()
        }
        val availableRecords = uiState.value.historyRecords.ifEmpty {
            historyRepository.getAllRecords()
        }
        val selected = recordId?.let { id -> availableRecords.firstOrNull { it.id == id } }
        manuallySelectedHistoryId = selected?.id
        currentConversationId = java.util.UUID.randomUUID().toString()
        conversationContext = ConversationContext(
            activeHistoryIds = selected?.id?.let { listOf(it) } ?: emptyList()
        )
        refreshMemoryInspector()
        launchOperation {
            aiMemoryRepository.ensureConversation(
                conversationId = currentConversationId,
                activeHistoryId = selected?.id
            )
        }
        updateState {
            it.copy(
                selectedHistoryId = selected?.id,
                showExtendedCandidateCards = false,
                historyEnabled = true,
                messages = listOf(
                    ChatMessage(
                        text = if (selected != null) {
                            dependencies.characterMessages().conversation.historySelected
                        } else {
                            dependencies.characterMessages().conversation.allHistoryConnected
                        },
                        isUser = false,
                        timestamp = currentTimeString()
                    )
                ),
                notice = if (selected != null) "기록을 선택했습니다." else "전체 히스토리를 선택했습니다."
            )
        }
        return true
    }

internal fun ChatSession.clearMessages() {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        cancelIdleMemoryProcessing()
        turns.cancel()
        pendingCandidateSelection = null
        manuallySelectedHistoryId = null
        contextAgentProfile = null
        contextAgentPlans.clear()
        contextAgentEnqueued.clear()
        contextAgentConversationId = null
        val endedConversationId = currentConversationId
        launchOperation {
            aiMemoryRepository.deletePendingHistorySelection(endedConversationId)
            refreshMemoryInspector()
        }
        currentConversationId = java.util.UUID.randomUUID().toString()
        conversationContext = ConversationContext()
        refreshMemoryInspector()
        launchOperation {
            aiMemoryRepository.ensureConversation(currentConversationId)
        }
        updateState {
            it.copy(
                messages = listOf(
                    ChatMessage(
                        text = dependencies.characterMessages().conversation.reset,
                        isUser = false,
                        timestamp = currentTimeString()
                    )
                ),
                showExtendedCandidateCards = false
            )
        }
    }

internal fun ChatSession.deleteStoredConversations() {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        turns.cancel()
        pendingCandidateSelection = null
        manuallySelectedHistoryId = null
        launchOperation {
            aiMemoryRepository.deleteAllConversationsAndQueue()
            currentConversationId = java.util.UUID.randomUUID().toString()
            conversationContext = ConversationContext()
            aiMemoryRepository.ensureConversation(currentConversationId)
            val queueStats = aiMemoryRepository.getQueueStats()
            updateState { state ->
                state.copy(
                    messages = listOf(
                        ChatMessage(
                            text = dependencies.characterMessages().conversation.storedConversationsDeleted,
                            isUser = false,
                            timestamp = currentTimeString()
                        )
                    ),
                    selectedHistoryId = null,
                    showExtendedCandidateCards = false,
                    memoryInspector = state.memoryInspector.copy(
                        conversationId = currentConversationId,
                        context = ConversationContext(),
                        lastQueryText = "",
                        lastQueryPrompt = "",
                        lastQueryRawResult = "",
                        lastQueryTrace = emptyList(),
                        lastQueryStatus = "-",
                        lastTemporalEvidence = "",
                        lastTemporalLexical = "",
                        lastTemporalConditions = "",
                        lastTemporalClassifications = "",
                        lastTemporalSemanticEvidence = "",
                        lastTemporalResolved = "",
                        lastTemporalPrompt = "",
                        lastTemporalRawResult = "",
                        lastTemporalSqlApplied = null,
                        lastTemporalSqlCandidateCount = null,
                        lastTemporalSqlQuery = "",
                        lastTemporalSqlResultIds = emptyList(),
                        lastTemporalCandidateSource = "",
                        lastHybridCandidates = emptyList(),
                        lastEmbeddingSearchAttempted = false,
                        retrievedHistoryIds = emptyList(),
                        lastContextPreview = "",
                        lastInjectedProfile = "", lastMemorySearchDebug = "",
                        lastInjectedProfileSource = ""
                    ),
                    notice = "저장된 대화와 대기 중인 메모리 큐를 비웠습니다."
                )
            }
            refreshMemoryInspector()
        }
    }

internal fun ChatSession.confirmHistoryCandidate(historyId: String) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        val candidate = uiState.value.historyRecords.firstOrNull { it.id == historyId } ?: return
        if (dependencies.gate.isBusy) return
        manuallySelectedHistoryId = historyId
        val pending = pendingCandidateSelection
        val performanceId = pending?.performanceId?.takeIf { it == performance.active("chat") } ?: if (pending != null) performance.begin("chat", "카드 선택 후 답변 (복원)") else null
        performance.phase(performanceId, "카드 선택 후 연결 / 저장")
        conversationContext = conversationContext.copy(
            activeHistoryIds = listOf(historyId),
            candidateHistoryIds = emptyList(),
            focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED
        )
        updateState { state ->
            state.copy(
                selectedHistoryId = historyId,
                showExtendedCandidateCards = false,
                memoryInspector = state.memoryInspector.copy(context = conversationContext),
                notice = "${candidate.locationAddress.ifBlank { "선택한 기록" }} 기록을 대화 대상으로 확정했습니다."
            )
        }
        launchTurn {
            try {
                aiMemoryRepository.ensureConversation(
                    conversationId = currentConversationId,
                    activeHistoryId = historyId
                )
                aiMemoryRepository.updateConversationActiveHistory(currentConversationId, historyId)
                if (pending != null && pending.conversationId == currentConversationId) {
                    aiMemoryRepository.attachPendingExtractionHistory(pending.sourceMessageId, historyId)
                    val assistantAlreadyAnswered = uiState.value.messages
                        .firstOrNull { it.id == pending.assistantMessageId }
                        ?.let { it.text.isNotBlank() && !it.isHistorySelectionPrompt }
                        ?: false
                    if (assistantAlreadyAnswered) {
                        enqueueTurnMemory(
                            conversationId = pending.conversationId,
                            sourceMessageId = pending.sourceMessageId,
                            historyId = historyId,
                            triggerReason = "user_message_after_answer_confirmation"
                        )
                    } else {
                        enqueueTurnMemory(
                            conversationId = pending.conversationId,
                            sourceMessageId = pending.sourceMessageId,
                            historyId = historyId,
                            triggerReason = "user_message_after_history_confirmation"
                        )
                    }
                    aiMemoryRepository.deletePendingHistorySelection(pending.conversationId)
                    pendingCandidateSelection = null
                    val directAnswer = if (pending.responseRequestType == HistoryRequestType.RETRIEVE) {
                        ResolvedHistoryAnswerBuilder.buildConfirmedAnswer(
                            candidate, pending.requestedOutputs, pending.userText, dependencies.characterMessages()
                        )
                    } else null
                    if (directAnswer != null) {
                        performance.phase(performanceId, "선택 기록 직접 답변 / 저장")
                        aiMemoryRepository.saveMessage(
                            id = pending.assistantMessageId,
                            conversationId = pending.conversationId,
                            role = "assistant",
                            text = directAnswer
                        )
                        updateAssistantMessage(pending.assistantMessageId, directAnswer)
                        updateState { state -> state.copy(
                            isGenerating = false,
                            memoryInspector = state.memoryInspector.copy(
                                lastContextPreview = "[USER CONFIRMED HISTORY]\nhistory_id=$historyId\n$directAnswer"
                            )
                        ) }
                        refreshMemoryInspector()
                        return@launchTurn
                    }
                    // Older pending selections may already have an answer produced before the
                    // card was chosen. Replace that answer using the selected history as well.
                    updateState { it.copy(isGenerating = true) }
                    performance.phase(performanceId, "선택 기록 관련 메모리 조회")
                    val relevantMemory = retrieveRelevantMemory(historyId, conversationContext)
                    generateMessage(
                        displayText = "",
                        promptText = pending.userText,
                        userMessageId = pending.sourceMessageId,
                        conversationId = pending.conversationId,
                        assistantMessageIdOverride = pending.assistantMessageId,
                        messagesAlreadyShown = true,
                        generationReserved = true,
                        relevantMemory = relevantMemory,
                        userConfirmedHistorySelection = true,
                        requestedOutputs = pending.requestedOutputs,
                        responseRequestType = pending.responseRequestType,
                        pipelineStartTimeMs = pending.pipelineStartMs
                    )
                }
                refreshMemoryInspector()
            } catch (error: Throwable) {
                performance.finish(performanceId, if (error is kotlinx.coroutines.CancellationException) "취소" else "실패", 0)
                throw error
            } finally {
                performance.finish(performanceId)
            }
        }
    }

internal suspend fun ChatSession.retrieveRelevantMemory(
        activeHistoryId: String?,
        context: ConversationContext
    ): RelevantMemory {
        val scopedHistoryIds = (listOfNotNull(activeHistoryId) + context.candidateHistoryIds).toSet()
        val mediaIds = historyRepository.getAllRecords()
            .asSequence()
            .filter { it.id in scopedHistoryIds }
            .flatMap { MediaCanonicalizer.allMediaIds(it).asSequence() }
            .distinct()
            .toList()
        return RelevantMemoryRetriever.retrieve(
            repository = aiMemoryRepository,
            activeHistoryId = activeHistoryId,
            candidateHistoryIds = context.candidateHistoryIds,
            mediaIds = mediaIds
        )
    }

internal fun ChatSession.setHistoryEnabled(enabled: Boolean) {
        if (!enabled) manuallySelectedHistoryId = null
        updateState {
            it.copy(
                historyEnabled = enabled,
                selectedHistoryId = if (enabled) it.selectedHistoryId else null,
                notice = if (!enabled) "히스토리 연동을 껐습니다." else it.notice
            )
        }
    }

internal fun ChatSession.setHistorySearchMode(mode: HistorySearchMode) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        updateState { it.copy(historySearchMode = mode, notice = "검색 모드: ${mode.name}") }
    }

internal fun ChatSession.setEmbeddingFallbackEnabled(enabled: Boolean) {
        if (uiState.value.isGenerating || uiState.value.isMemoryProcessing) return
        updateState { it.copy(embeddingFallbackEnabled = enabled, notice = "임베딩 fallback: ${if (enabled) "ON" else "OFF"}") }
    }

internal fun ChatSession.consumeNotice() {
        updateState { it.copy(notice = null) }
    }
