package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.chat.domain.ChatMessages

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.context.ContextUpdateResult
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.HistoryContextLink
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.feature.chat.context.LightweightContextUpdater
import com.example.chatagent.feature.chat.context.EntityContextResolver
import com.example.chatagent.feature.chat.prompt.ResolvedHistoryAnswerBuilder
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.SearchDebugLogger
import com.example.chatagent.feature.chat.retrieval.NeighborhoodConversationResolver
import com.example.chatagent.feature.chat.retrieval.embedding.LlamaTextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalInterpretation
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

internal fun ChatSession.sendMessage(
    text: String,
    requireCandidateSelection: Boolean = true,
    photoUri: String? = null
): Boolean {
    val displayText = text.trim().ifEmpty { if (photoUri != null) DEFAULT_PHOTO_QUESTION else "" }
    val modelText = ChatInputNormalizer.forModel(displayText)
    if (modelText.isEmpty()) return false
    // Snapshot completed dialogue before appending this turn and its progress placeholder.
    val recentAgentDialogue = uiState.value.messages
        .filter { it.text.isNotBlank() && !it.preservesRecommendationContext }
        .takeLast(6)
        .map { com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn(it.isUser, it.text.take(400)) }
    val previousAssistantText = uiState.value.messages.lastOrNull { !it.isUser }?.text
    val previousUserText = uiState.value.messages.lastOrNull { it.isUser }?.text
    cancelIdleMemoryProcessing()
    val state = uiState.value
    if (dependencies.gate.isBusy || state.isGenerating || state.isMemoryProcessing || state.memoryInspector.embeddingBusy) {
        updateState { it.copy(notice = ChatMessages.Status.waitToSend) }
        return false
    }
        updateState { state -> state.copy(isGenerating = true, memoryInspector = state.memoryInspector.copy(
            lastInjectedProfile = "", lastMemorySearchDebug = "", lastInjectedProfileSource = ""
        )) }
        val userMessageId = "user_${java.util.UUID.randomUUID()}"
        val assistantMessageId = "assistant_${java.util.UUID.randomUUID()}"
        val targetConversationId = currentConversationId
        val pipelineStartTime = dependencies.elapsedMillis()
        val performanceId = performance.begin("chat", "채팅 / 히스토리 반환")
        performance.phase(performanceId, "입력 저장")
        updateState { state ->
            state.copy(
                messages = state.messages +
                    ChatMessage(
                        id = userMessageId,
                        photoUri = photoUri,
                        text = displayText,
                        isUser = true,
                        timestamp = currentTimeString()
                    ) +
                    ChatMessage(
                        id = assistantMessageId,
                        photoUri = photoUri,
                        text = if (photoUri != null) "사진을 살펴보는 중…" else ChatMessages.Status.interpreting,
                        isUser = false,
                        timestamp = currentTimeString()
                    )
            )
        }
        launchTurn {
            try {
                // Preserve original user evidence before loading a model or interpreting a query.
                aiMemoryRepository.ensureConversation(targetConversationId, conversationContext.activeHistoryIds.singleOrNull())
                aiMemoryRepository.saveMessage(userMessageId, targetConversationId, "user", displayText, photoUri)
                // 사진 질문은 기록 검색 전에 같은 대화 턴에서 비전 모델로 처리한다.
                if (photoUri != null) {
                    val partial = StringBuilder()
                    val answer = answerPhoto(photoUri, displayText, state.messages) { token ->
                        partial.append(token)
                        updateAssistantMessage(assistantMessageId, partial.toString())
                    }
                    aiMemoryRepository.saveMessage(assistantMessageId, targetConversationId, "assistant", answer, photoUri)
                    updateAssistantMessage(assistantMessageId, answer)
                    updateState { it.copy(isGenerating = false) }
                    scheduleIdleMemoryProcessing()
                    return@launchTurn
                }
                updateAssistantMessage(assistantMessageId, ChatMessages.Status.preparingModel)
                performance.phase(performanceId, "대화 모델 로드")
                val modelLoad = ensureConversationModelLoaded()
                if (modelLoad.isFailure) {
                    val message = modelLoad.exceptionOrNull()?.message ?: "대화 모델을 불러오지 못했습니다."
                    updateAssistantMessage(assistantMessageId, ChatMessages.Status.generationFailed(message))
                    updateState { it.copy(isGenerating = false, notice = message) }
                    performance.finish(performanceId, "모델 로드 실패", 0)
                    return@launchTurn
                }
                updateAssistantMessage(assistantMessageId, ChatMessages.Status.interpreting)
                performance.phase(performanceId, "질의 해석 / 검색")
                if (uiState.value.historySearchMode == HistorySearchMode.TOOL_AGENT_LOOP) {
                    runAgentLoopTurn(modelText, recentAgentDialogue, userMessageId, assistantMessageId, targetConversationId)
                    scheduleIdleMemoryProcessing()
                    return@launchTurn
                }
                val contextPlan = if (uiState.value.historySearchMode == HistorySearchMode.CONTEXT_AGENT)
                    prepareContextAgent(modelText, recentAgentDialogue, userMessageId) else null
                val retrieval = retrieveChatHistory(modelText, recentAgentDialogue, contextPlan = contextPlan)
                if (contextPlan != null) updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
                    lastQueryTrace = contextAgentTrace + state.memoryInspector.lastQueryTrace)) }

                performance.phase(performanceId, "컨텍스트 라우팅 / 저장")
                if (retrieval.requestExecution.type == com.example.chatagent.feature.chat.retrieval.HistoryRequestType.RECOMMEND) {
                    completeRecommendation(
                        retrieval.extractedQuery?.recommend?.domains.orEmpty(), displayText,
                        userMessageId, assistantMessageId, targetConversationId, retrieval.extractedQuery
                    )
                    scheduleIdleMemoryProcessing()
                    return@launchTurn
                }
                val allRecords = retrieval.records
                val neighborhoodRequest = if (manuallySelectedHistoryId != null &&
                    uiState.value.selectedHistoryId == manuallySelectedHistoryId) null else
                    NeighborhoodConversationResolver.detect(displayText, previousUserText, previousAssistantText)
                val neighborhoodAnswer = when (neighborhoodRequest) {
                    NeighborhoodConversationResolver.Request.TopWalkNeighborhood ->
                        NeighborhoodConversationResolver.topWalkAnswer(allRecords, dependencies.characterMessages())
                    is NeighborhoodConversationResolver.Request.WalksIn -> {
                        val condition = QueryCondition("LOCATION", neighborhoodRequest.name, neighborhoodRequest.name)
                        val walkIds = allRecords.filter { it.isWalkRecord }.map { it.id }
                        val count = historyRepository.searchFieldConditionMatches(walkIds, listOf(condition))
                            .get(condition).orEmpty().size
                        NeighborhoodConversationResolver.walksInAnswer(
                            neighborhoodRequest.name, count, neighborhoodRequest.correctEarlierCount, dependencies.characterMessages())
                    }
                    null -> null
                }
                val entityUpdate = EntityContextResolver.update(displayText, conversationContext.activeEntities,
                    allRecords, retrieval.extractedQuery?.conditions.orEmpty(), previousAssistantText)
                val retrievedIds = retrieval.historyIds
                val hybridEvidenceText = retrieval.evidence
                val retrievalText = modelText
                val directAnswer = neighborhoodAnswer ?: retrieval.requestExecution.directAnswer
                if (neighborhoodAnswer != null) SearchDebugLogger.d(
                    "neighborhood answer: request=$neighborhoodRequest records=${allRecords.size}")
                if (directAnswer != null) {
                    conversationContext = conversationContext.copy(activeEntities = entityUpdate.active)
                    aiMemoryRepository.ensureConversation(
                        conversationId = targetConversationId,
                        activeHistoryId = conversationContext.activeHistoryIds.firstOrNull()
                    )
                    aiMemoryRepository.saveMessage(
                        id = userMessageId,
                        conversationId = targetConversationId,
                        role = "user",
                        text = displayText
                    )
                    aiMemoryRepository.saveMessageEntityLinks(userMessageId, entityUpdate.linked)
                    aiMemoryRepository.saveMessage(
                        id = assistantMessageId,
                        conversationId = targetConversationId,
                        role = "assistant",
                        text = directAnswer
                    )
                    enqueueTurnMemory(
                        conversationId = targetConversationId,
                        sourceMessageId = userMessageId,
                        historyId = null,
                        triggerReason = "user_message"
                    )
                    updateAssistantMessage(assistantMessageId, directAnswer)
                    updateState { it.copy(isGenerating = false) }
                    refreshMemoryInspector()
                    scheduleIdleMemoryProcessing()
                    return@launchTurn
                }
                updateAssistantMessage(assistantMessageId, ChatMessages.Status.thinking)
                val manuallySelectedHistory = manuallySelectedHistoryId?.takeIf { historyId ->
                    uiState.value.selectedHistoryId == historyId &&
                        conversationContext.activeHistoryIds.singleOrNull() == historyId &&
                        allRecords.any { it.id == historyId }
                }
                val standaloneEntitySwitch =
                    contextPlan == null && manuallySelectedHistory == null &&
                    retrieval.requestExecution.type == com.example.chatagent.feature.chat.retrieval.HistoryRequestType.CONVERSATION &&
                        retrieval.extractedQuery?.request?.type == "conversation" &&
                        EntityContextResolver.startsStandaloneSubject(displayText, entityUpdate.linked)
                val plannedHistoryUpdate = contextAgentHistoryUpdate(contextPlan)
                val historyContextUpdate = when {
                    plannedHistoryUpdate != null -> plannedHistoryUpdate
                    standaloneEntitySwitch -> ContextUpdateResult(
                        context = ConversationContext(activeEntities = entityUpdate.active), links = emptyList()
                    )
                    retrieval.exactOutputHistoryIds != null -> {
                        val ids = retrieval.exactOutputHistoryIds
                        ContextUpdateResult(
                            context = ConversationContext(
                                activeHistoryIds = ids.singleOrNull()?.let(::listOf).orEmpty(),
                                candidateHistoryIds = ids.takeIf { it.size > 1 }.orEmpty(),
                                focusStatus = when (ids.size) {
                                    0 -> HistoryFocusStatus.GLOBAL
                                    1 -> HistoryFocusStatus.CONFIRMED
                                    else -> HistoryFocusStatus.CANDIDATE
                                }
                            ),
                            links = ids.mapIndexed { index, id ->
                                HistoryContextLink(id, if (ids.size == 1) "active" else "candidate",
                                    if (ids.size == 1) 1f else (0.8f - index * 0.05f).coerceAtLeast(0.1f))
                            }
                        )
                    }
                    !uiState.value.historyEnabled -> null
                    retrieval.requestExecution.type ==
                        com.example.chatagent.feature.chat.retrieval.HistoryRequestType.SUMMARIZE -> null
                    retrieval.requestExecution.type ==
                        com.example.chatagent.feature.chat.retrieval.HistoryRequestType.CONVERSATION -> {
                        (manuallySelectedHistory ?: retrieval.conversationLinkedHistoryId)?.let { historyId ->
                            ContextUpdateResult(
                                context = conversationContext.copy(
                                    activeHistoryIds = listOf(historyId), candidateHistoryIds = emptyList(),
                                    focusStatus = HistoryFocusStatus.CONFIRMED),
                                links = listOf(HistoryContextLink(historyId, "active", 1f))
                            )
                        } ?: ContextUpdateResult(
                            context = conversationContext,
                            links = buildList {
                                conversationContext.activeHistoryIds.forEach { historyId ->
                                    add(HistoryContextLink(historyId, "active", 1f))
                                }
                                conversationContext.candidateHistoryIds.forEachIndexed { index, historyId ->
                                    add(HistoryContextLink(historyId, "candidate", (0.8f - index * 0.1f).coerceAtLeast(0.1f)))
                                }
                            }
                        )
                    }
                    else -> LightweightContextUpdater.update(
                        userMessage = retrievalText,
                        histories = allRecords,
                        previous = conversationContext,
                        manualHistoryId = uiState.value.selectedHistoryId,
                        structuredHistoryIds = retrievedIds,
                        blockUnscopedFallback = retrieval.hardTemporalConstraintApplied || retrieval.hardLocationConstraintApplied
                    )
                }
                val contextUpdate = historyContextUpdate?.copy(
                    context = historyContextUpdate.context.copy(activeEntities = entityUpdate.active)
                )
                if (contextUpdate == null) conversationContext = conversationContext.copy(activeEntities = entityUpdate.active)
                SearchDebugLogger.d(
                    "context routing: previous=${conversationContext.activeHistoryIds}, " +
                        "selected=${uiState.value.selectedHistoryId ?: "-"}, " +
                        "retrieved=$retrievedIds, " +
                        "nextActive=${contextUpdate?.context?.activeHistoryIds.orEmpty()}, " +
                        "nextCandidates=${contextUpdate?.context?.candidateHistoryIds.orEmpty()}"
                )
                if (contextUpdate != null) {
                    conversationContext = contextUpdate.context
                    manuallySelectedHistoryId = manuallySelectedHistoryId?.takeIf { it in contextUpdate.context.activeHistoryIds }
                    updateState { state ->
                        state.copy(
                            showExtendedCandidateCards = retrieval.exactOutputHistoryIds?.size?.let { it >= 4 } == true,
                            memoryInspector = state.memoryInspector.copy(
                                retrievedHistoryIds = contextUpdate.context.activeHistoryIds +
                                    contextUpdate.context.candidateHistoryIds
                            )
                        )
                    }
                    refreshMemoryInspector()
                    val activeHistoryId = contextUpdate.context.activeHistoryIds.firstOrNull()
                    if (activeHistoryId != null && activeHistoryId != uiState.value.selectedHistoryId) {
                        updateState { it.copy(selectedHistoryId = activeHistoryId, historyEnabled = true) }
                    } else if (standaloneEntitySwitch ||
                        contextUpdate.context.focusStatus == com.example.chatagent.feature.chat.context.HistoryFocusStatus.CANDIDATE ||
                        retrieval.exactOutputHistoryIds?.isEmpty() == true ||
                        (retrieval.hardLocationConstraintApplied && retrievedIds.isEmpty())) {
                        updateState { it.copy(selectedHistoryId = null, historyEnabled = true) }
                    }
                } else {
                    updateState { state ->
                        state.copy(
                            showExtendedCandidateCards = false,
                            memoryInspector = state.memoryInspector.copy(retrievedHistoryIds = emptyList())
                        )
                    }
                }
                val activeHistoryId = contextUpdate?.context?.activeHistoryIds?.firstOrNull()
                val confirmedSelectedId = if (contextUpdate?.context?.focusStatus == com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED) {
                    activeHistoryId ?: uiState.value.selectedHistoryId
                } else {
                    activeHistoryId
                }
                aiMemoryRepository.ensureConversation(
                    conversationId = targetConversationId,
                    activeHistoryId = confirmedSelectedId
                )
                val savedMessageId = userMessageId
                aiMemoryRepository.saveMessageEntityLinks(savedMessageId, entityUpdate.linked)
                if (contextUpdate != null) {
                    aiMemoryRepository.saveContextLinks(savedMessageId, contextUpdate.links)
                    aiMemoryRepository.updateConversationActiveHistory(
                        conversationId = targetConversationId,
                        activeHistoryId = activeHistoryId
                    )
                }
                retrieval.exactOutputHistoryIds?.takeIf { it.size <= 1 }?.let { exactIds ->
                    val answer = exactIds.singleOrNull()
                        ?.let { id -> allRecords.firstOrNull { it.id == id } }
                        ?.let { record -> ResolvedHistoryAnswerBuilder.buildDirectAnswer(record, retrieval.requestedOutputs, dependencies.characterMessages()) }
                        ?: dependencies.characterMessages().conversation.noMatchingRecord
                    aiMemoryRepository.saveMessage(
                        id = assistantMessageId,
                        conversationId = targetConversationId,
                        role = "assistant",
                        text = answer
                    )
                    enqueueTurnMemory(
                        conversationId = targetConversationId,
                        sourceMessageId = savedMessageId,
                        historyId = exactIds.singleOrNull(),
                        triggerReason = "user_message"
                    )
                    updateAssistantMessage(assistantMessageId, answer)
                    updateState { it.copy(isGenerating = false) }
                    refreshMemoryInspector()
                    scheduleIdleMemoryProcessing()
                    return@launchTurn
                }
                val needsCandidateSelection = requireCandidateSelection &&
                    retrieval.requestExecution.type !=
                    com.example.chatagent.feature.chat.retrieval.HistoryRequestType.CONVERSATION &&
                    contextUpdate?.context?.focusStatus ==
                    com.example.chatagent.feature.chat.context.HistoryFocusStatus.CANDIDATE &&
                    (if (retrieval.exactOutputHistoryIds != null) {
                        contextUpdate.context.candidateHistoryIds.size >= 2
                    } else {
                        contextUpdate.context.candidateHistoryIds.size in ChatSession.OPTIONAL_CANDIDATE_MIN..ChatSession.OPTIONAL_CANDIDATE_MAX
                    })
                if (needsCandidateSelection) {
                    enqueueTurnMemory(
                        conversationId = targetConversationId,
                        sourceMessageId = savedMessageId,
                        historyId = null,
                        triggerReason = "user_message"
                    )
                    pendingCandidateSelection = ChatSession.PendingCandidateSelection(
                        sourceMessageId = savedMessageId,
                        performanceId = performanceId,
                        pipelineStartMs = pipelineStartTime,
                        assistantMessageId = assistantMessageId,
                        userText = modelText,
                        conversationId = targetConversationId,
                        requestedOutputs = retrieval.requestedOutputs,
                        responseRequestType = retrieval.requestExecution.type
                    )
                    aiMemoryRepository.savePendingHistorySelection(
                        conversationId = targetConversationId,
                        sourceMessageId = savedMessageId,
                        assistantMessageId = assistantMessageId,
                        userText = modelText,
                        candidateHistoryIds = contextUpdate.context.candidateHistoryIds
                    )
                    aiMemoryRepository.saveMessage(
                        id = assistantMessageId,
                        conversationId = targetConversationId,
                        role = "assistant",
                        text = dependencies.characterMessages().conversation.selectHistoryCard
                    )
                    updateAssistantMessage(assistantMessageId, dependencies.characterMessages().conversation.selectHistoryCard,
                        isHistorySelectionPrompt = true)
                    performance.phase(performanceId, "카드 선택 대기", waiting = true)
                    updateState { it.copy(isGenerating = false) }
                    refreshMemoryInspector()
                    return@launchTurn
                }
                enqueueTurnMemory(
                    conversationId = targetConversationId,
                    sourceMessageId = savedMessageId,
                    historyId = confirmedSelectedId,
                    triggerReason = "user_message"
                )
                performance.phase(performanceId, "관련 메모리 / 위치 조회")
                val relevantMemory = retrieveRelevantMemory(
                    activeHistoryId = confirmedSelectedId,
                    context = conversationContext
                )
                val currentLocation = cancellableResult { dependencies.currentLocation() }.getOrNull()
                // 저장과 큐 등록을 보장한 뒤 답변을 시작한다.
                generateMessage(
                    displayText = displayText,
                    promptText = modelText,
                    userMessageId = userMessageId,
                    conversationId = targetConversationId,
                    assistantMessageIdOverride = assistantMessageId,
                    messagesAlreadyShown = true,
                    generationReserved = true,
                    relevantMemory = relevantMemory,
                    matchedEvidenceContext = hybridEvidenceText,
                    pipelineStartTimeMs = pipelineStartTime,
                    currentLocation = currentLocation,
                    skipDefaultHistoryContext = retrieval.requestExecution.type ==
                        com.example.chatagent.feature.chat.retrieval.HistoryRequestType.SUMMARIZE,
                    requestedOutputs = retrieval.requestedOutputs,
                    responseRequestType = retrieval.requestExecution.type
                )
            } catch (error: CancellationException) {
                updateAssistantMessage(assistantMessageId, ChatMessages.Status.cancelled)
                updateState { it.copy(isGenerating = false) }
                throw error
            } catch (error: Throwable) {
                performance.finish(performanceId, "실패", 0)
                if (photoUri != null) updateAssistantMessage(assistantMessageId, "사진 대화 실패: ${error.message}")
                if (error is QueryInterpretationFailure) {
                    val prior = previousRecommendation()?.recommendation
                    updateAssistantMessage(assistantMessageId, error.message.orEmpty())
                    updateState { state -> state.copy(messages = state.messages.map {
                        if (it.id == assistantMessageId) it.copy(preservesRecommendationContext = prior != null) else it
                    }) }
                }
                updateState {
                    it.copy(
                        isGenerating = false,
                        notice = if (photoUri != null || error is QueryInterpretationFailure) error.message else "메시지를 저장하지 못했습니다: ${error.message ?: "알 수 없는 오류"}"
                    )
                }
                scheduleIdleMemoryProcessing()
            } finally {
                if (pendingCandidateSelection?.performanceId != performanceId) {
                    performance.finish(performanceId,
                        if (kotlinx.coroutines.currentCoroutineContext().isActive) "완료" else "취소",
                        if (kotlinx.coroutines.currentCoroutineContext().isActive) 1 else 0)
                }
            }
        }
        return true
    }

    /**
     * Runs the embedding baseline inside the same model lifecycle used by the
     * Inspector. Conversation routing must never leave the embedding model
     * resident, otherwise the next Gemma generation can race native teardown.
     */

internal suspend fun ChatSession.searchHistorySemanticallyForConversation(
        query: String,
        mode: HistorySearchMode = HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID,
        temporalEvidence: TemporalEvidence? = null
    ): List<HybridHistorySearchResult> {
        val model = models.getEmbeddingModelFile() ?: return emptyList()
        if (historyRepository.getStoredHistoryEmbeddings().isEmpty()) return emptyList()

        val conversationModel = uiState.value.activeModelFile
        updateState {
            it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = true, embeddingError = null))
        }
        return try {
            modelSwitchCoordinator.withEmbeddingModel(conversationModel, model) {
                historySearchCoordinator.search(
                    query,
                    HistorySearchMode.EMBEDDING_ONLY,
                    LlamaTextEmbeddingModel(embeddingEngineManager),
                    temporalEvidence = temporalEvidence,
                    topK = ChatSession.SEMANTIC_ROUTING_TOP_K
                )
                .map { result ->
                    HybridHistorySearchResult(
                        semantic = com.example.chatagent.feature.chat.retrieval.embedding.HistorySemanticSearchResult(
                            result.historyId,
                            result.score ?: 0f,
                            result.wholeScore ?: 0f,
                            result.locationScore,
                            result.noteScore,
                            result.weatherScore,
                            result.mediaScore
                        ),
                        temporalScore = 0f,
                        fusedScore = result.score ?: 0f
                    )
                }
            }
        } finally {
            updateState {
                it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = false))
            }
        }
    }

internal suspend fun ChatSession.searchHybridCandidates(
        query: String,
        extracted: ExtractedSearchQuery?,
        temporalInterpretation: TemporalInterpretation = TemporalInterpretation(),
        temporalSqlApplied: Boolean = false,
        temporalSqlCandidateIds: List<String>? = null,
        sqlConditionMatches: Map<com.example.chatagent.feature.chat.retrieval.query.QueryCondition, Set<String>> = emptyMap(),
        semanticSearchRequested: Boolean = false,
        topK: Int = ChatSession.SEMANTIC_ROUTING_TOP_K
    ): List<ScoredHistoryCandidate> {
        if (extracted == null) return emptyList()
        val model = models.getEmbeddingModelFile() ?: return emptyList()
        // Resolver는 모델 condition이 비어 있어도 lexical 결과(시각/daypart/recency)를
        // 적용해야 한다. 모델 미사용/실패 fallback에서도 clock 우선순위와 recency hint를
        // 잃지 않도록 항상 동일한 조합 경로를 사용한다.
        val temporal = TemporalQueryResolver.resolve(
            temporalInterpretation.conditions,
            lexical = temporalInterpretation.lexical
        )
        val conversationModel = uiState.value.activeModelFile
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = true, embeddingError = null)) }
        return try {
            modelSwitchCoordinator.withEmbeddingModel(conversationModel, model) {
                historySearchCoordinator.searchHybridCandidates(
                    queryText = query,
                    extracted = extracted,
                    semanticEvidence = temporalInterpretation.semanticEvidence,
                    semanticSearchRequested = semanticSearchRequested,
                    temporal = temporal,
                    model = LlamaTextEmbeddingModel(embeddingEngineManager),
                    topK = topK,
                    temporalSqlApplied = temporalSqlApplied,
                    temporalSqlCandidateIds = temporalSqlCandidateIds,
                    sqlConditionMatches = sqlConditionMatches
                )
            }
        } finally {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = false)) }
        }
    }

/** Uses only each extracted WEATHER phrase; no History text participates in classification. */
internal suspend fun ChatSession.normalizeWeatherConditionsForSearch(
    conditions: List<com.example.chatagent.feature.chat.retrieval.query.QueryCondition>
): com.example.chatagent.feature.chat.retrieval.condition.WeatherNormalizationResult {
    val weatherConditions = conditions.filter { it.field.equals("WEATHER", ignoreCase = true) }
    if (weatherConditions.isEmpty()) {
        return com.example.chatagent.feature.chat.retrieval.condition.WeatherNormalizationResult(conditions, emptyList())
    }
    val normalizer = com.example.chatagent.feature.chat.retrieval.condition.WeatherSemanticNormalizer()
    if (weatherConditions.all {
            com.example.chatagent.feature.chat.retrieval.condition.WeatherSemanticNormalizer.canonicalValue(it.value) != null
        }) {
        // Canonical extractor output does not need a native model switch.
        return normalizer.normalize(conditions, object : com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = error("Canonical weather must not embed")
        })
    }
    if (!uiState.value.embeddingFallbackEnabled) {
        return com.example.chatagent.feature.chat.retrieval.condition.WeatherNormalizationResult(conditions, emptyList())
    }
    val embeddingFile = models.getEmbeddingModelFile()
        ?: return com.example.chatagent.feature.chat.retrieval.condition.WeatherNormalizationResult(conditions, emptyList())
    val conversationModel = uiState.value.activeModelFile
    updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = true, embeddingError = null)) }
    return try {
        modelSwitchCoordinator.withEmbeddingModel(conversationModel, embeddingFile) {
            normalizer.normalize(
                conditions,
                com.example.chatagent.feature.chat.retrieval.embedding.LlamaTextEmbeddingModel(embeddingEngineManager)
            )
        }
    } finally {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(embeddingBusy = false)) }
    }
}
