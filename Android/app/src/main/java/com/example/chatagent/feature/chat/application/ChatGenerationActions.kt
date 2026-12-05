package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.ai.prompt.sanitizeLlmText

import com.example.chatagent.feature.chat.domain.ChatMessages

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.domain.InferenceMetrics
import com.example.chatagent.feature.memory.retrieval.RelevantMemory
import com.example.chatagent.feature.memory.profile.RelevantProfileSelector
import com.example.chatagent.feature.memory.retrieval.GraphMemoryRetriever
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.MemorySearchQueryBuilder
import com.example.chatagent.feature.memory.summary.ConversationMemoFormatter
import com.example.chatagent.feature.chat.prompt.HistoryResponsePromptBuilder

import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.feature.chat.prompt.ResolvedHistoryAnswerBuilder
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import com.example.chatagent.feature.chat.retrieval.query.InterpretationHintBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.update

internal suspend fun ChatSession.generateMessage(
        displayText: String,
        promptText: String,
        memoTargetId: String? = null,
        showInConversation: Boolean = true,
        enableContextualFollowUp: Boolean = true,
        userMessageId: String? = null,
        conversationId: String = currentConversationId,
        generationReserved: Boolean = false,
        assistantMessageIdOverride: String? = null,
        messagesAlreadyShown: Boolean = false,
        relevantMemory: RelevantMemory = RelevantMemory.EMPTY,
        matchedEvidenceContext: String? = null,
        userConfirmedHistorySelection: Boolean = false,
        pipelineStartTimeMs: Long? = null,
        currentLocation: String? = null,
        skipDefaultHistoryContext: Boolean = false,
        outputLookupContext: String? = null,
        requestedOutputs: List<String> = emptyList(),
        responseRequestType: HistoryRequestType? = null
    ) {
        currentCoroutineContext().ensureActive()
        val callbackToken = turns.current
        val trimmed = promptText.trim()
        if (trimmed.isEmpty()) return
        if (uiState.value.isGenerating && !generationReserved) return

        val contextFields = com.example.chatagent.feature.chat.prompt.QueryContextFields.from(
            uiState.value.memoryInspector.takeIf { it.lastQueryText.trim() == displayText.ifBlank { trimmed }.trim() }
                ?.lastExtractedSearchQuery)
        val memorySearchQuery = MemorySearchQueryBuilder.build(
            displayText.ifBlank { trimmed }, uiState.value.messages, userMessageId, assistantMessageIdOverride)
        val includeMemoryTime = contextFields.any { it == "DATE" || it == "TIME" }
        val profileResult = if (showInConversation && memoTargetId == null &&
            responseRequestType != HistoryRequestType.SUMMARIZE) {
            if (uiState.value.historySearchMode == com.example.chatagent.feature.chat.retrieval.HistorySearchMode.CONTEXT_AGENT)
                contextAgentProfile ?: ProfileContextResult(null, "Context Agent · 선택된 프로필 없음")
            else retrieveProfileContext(memorySearchQuery, contextFields)
        } else ProfileContextResult(null, "이 요청은 프로필 검색 대상이 아님")
        val profileContext = profileResult.context

        performance.phase(performance.active("chat"), "답변 모델 준비")
        val modelLoad = ensureConversationModelLoaded()
        if (modelLoad.isFailure) {
            performance.finish(performance.active("chat"), "답변 모델 로드 실패", 0)
            val message = modelLoad.exceptionOrNull()?.message ?: ChatMessages.Status.modelLoadFailed
            updateState { it.copy(isGenerating = false, isSavingMemo = false, notice = message) }
            return
        }

        val assistantMessageId = assistantMessageIdOverride ?: "assistant_${java.util.UUID.randomUUID()}"
        val currentHistory = uiState.value.messages
        updateState { state ->
            if (showInConversation && !messagesAlreadyShown) {
                val userMessage = ChatMessage(
                    id = userMessageId ?: "user_${java.util.UUID.randomUUID()}",
                    text = displayText.trim(),
                    isUser = true,
                    timestamp = currentTimeString()
                )
                val initialAssistantMessage = ChatMessage(
                    id = assistantMessageId,
                    text = "",
                    isUser = false,
                    timestamp = currentTimeString(),
                    metrics = null
                )
                state.copy(
                    messages = state.messages + userMessage + initialAssistantMessage,
                    isGenerating = true
                )
            } else {
                // 메모 정리는 채팅에 가짜 사용자/AI 메시지를 남기지 않고 별도 작업으로 실행하거나,
                // 이미 메시지가 화면에 추가된 경우(messagesAlreadyShown) 생성 상태만 보장한다.
                state.copy(isGenerating = true)
            }
        }

        performance.phase(performance.active("chat"), "답변 프롬프트 구성")
        // Qwen ChatML 포맷 프롬프트 생성
        val allRecords = historyRepository.getAllRecords()
        val promptContext = conversationContext.takeIf {
            it.activeHistoryIds.isNotEmpty() || it.candidateHistoryIds.isNotEmpty() ||
                it.recentKeywords.isNotEmpty()
        } ?: uiState.value.selectedHistoryId?.let { selectedId -> ConversationContext(activeHistoryIds = listOf(selectedId)) }
        val hasExplicitHistoryScope = promptContext?.activeHistoryIds.orEmpty().isNotEmpty() ||
            promptContext?.candidateHistoryIds.orEmpty().isNotEmpty()
        val includeUnscopedHistory = responseRequestType != HistoryRequestType.CONVERSATION ||
            hasExplicitHistoryScope
        val historyContext = if (skipDefaultHistoryContext) null else conversationPromptCoordinator.buildHistoryContext(
            enabled = uiState.value.historyEnabled,
            query = trimmed,
            histories = allRecords,
            conversationContext = conversationContext,
            selectedHistoryId = uiState.value.selectedHistoryId,
            interpretationHint = uiState.value.memoryInspector.lastExtractedSearchQuery?.let {
                InterpretationHintBuilder.build(it)
            } ?: InterpretationHintBuilder.build(
                topics = emptySet(),
                intent = uiState.value.memoryInspector.lastExtractedSearchQuery?.intent
            ),
            relevantMemory = relevantMemory,
            currentLocation = currentLocation,
            userConfirmedHistorySelection = userConfirmedHistorySelection,
            includeUnscopedHistory = includeUnscopedHistory,
            extractedFields = contextFields.takeIf { responseRequestType == HistoryRequestType.CONVERSATION || responseRequestType == null }
        )
        val responseInstruction = HistoryResponsePromptBuilder.build(
            responseRequestType, trimmed, multipleFieldRecords = outputLookupContext != null
        )
        val resolvedAnswer = if (responseRequestType == HistoryRequestType.RETRIEVE) {
            val confirmedId = promptContext?.activeHistoryIds?.singleOrNull()
            ResolvedHistoryAnswerBuilder.build(
                allRecords.firstOrNull { it.id == confirmedId },
                requestedOutputs, dependencies.characterMessages()
            )
        } else null
        val finalHistoryContext = listOfNotNull(
            conversationContext.activeEntities.takeIf { it.isNotEmpty() }?.joinToString(
                prefix = "[현재 대화 대상]\n", separator = "\n"
            ) { "${it.type.name}: ${it.label}" }?.plus("\n지시어가 이 대상을 명확히 가리킬 때만 사용하세요."),
            responseInstruction,
            profileContext,
            outputLookupContext ?: resolvedAnswer,
            historyContext,
            matchedEvidenceContext?.takeIf { outputLookupContext == null }?.let { evidence ->
                HistoryResponsePromptBuilder.evidenceSection(responseRequestType, evidence)
            }
        ).joinToString("\n\n").ifBlank { null }
        val formattedPrompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = trimmed,
            systemPrompt = com.example.chatagent.feature.chat.prompt.ChatPromptPolicy.withCharacter(
                dependencies.characterStylePrompt()
            ),
            history = currentHistory,
            historyContext = finalHistoryContext,
            enableContextualFollowUp = enableContextualFollowUp,
            modelName = uiState.value.activeModelFile?.absolutePath,
            excludedHistoryMessageIds = setOfNotNull(userMessageId, assistantMessageId)
        )
        val injectedProfile = profileContext?.lines().orEmpty()
            .filter { it.startsWith("- ") && formattedPrompt.contains(it) }
            .joinToString("\n")
        if (uiState.value.historySearchMode == com.example.chatagent.feature.chat.retrieval.HistorySearchMode.CONTEXT_AGENT) {
            contextAgentProfile = profileResult.onlyInjected(formattedPrompt)
        }
        updateState { state ->
            state.copy(memoryInspector = state.memoryInspector.copy(
                lastContextPreview = finalHistoryContext ?: "-",
                lastInjectedProfile = injectedProfile,
                lastMemorySearchDebug = GraphMemoryRetriever.debugText(memorySearchQuery,
                    profileResult.reason, profileResult.candidates, profileContext, formattedPrompt, profileResult.includeTime),
                lastInjectedProfileSource = if (profileContext != null && injectedProfile.isBlank())
                    "일반 대화 · 입력 길이 제한으로 생략"
                else if (injectedProfile.isBlank()) "일반 대화 · ${profileResult.reason}" else "일반 대화"
            ))
        }

        try {
        performance.phase(performance.active("chat"), "답변 생성")
        generationCoordinator.generateAwait(
            prompt = formattedPrompt,
            pipelineStartTimeMs = pipelineStartTimeMs,
            onUpdate = update@{ text, metrics ->
                if (!turns.isCurrent(callbackToken)) return@update
                if (showInConversation) {
                    updateAssistantMessage(assistantMessageId, sanitizeLlmText(text), metrics)
                }
            },
            onDone = done@{ text, finalMetrics ->
                if (!turns.isCurrent(callbackToken)) return@done
                performance.phase(performance.active("chat"), "답변 저장 / 후처리")
                val cleaned = sanitizeLlmText(text).ifEmpty { ChatMessages.Status.incompleteAnswer }
                if (showInConversation) {
                    updateAssistantMessage(assistantMessageId, cleaned, finalMetrics)
                    aiMemoryRepository.saveMessage(
                        id = assistantMessageId,
                        conversationId = conversationId,
                        role = "assistant",
                        text = cleaned
                    )
                    // 답변을 저장하고, 메모리 추출은 큐에 쌓아 Status에서 수동 실행한다.
                    refreshMemoryInspector()
                }
                val noteCreated = memoTargetId?.let { appendSummaryToMemo(it, cleaned) } ?: false
                updateState { it.copy(isGenerating = false, isSavingMemo = false) }
                if (noteCreated) {
                    processMemoryAfterNoteCreated()
                } else {
                    scheduleIdleMemoryProcessing()
                }
            },
            onError = failed@{ error, errorMetrics ->
                if (!turns.isCurrent(callbackToken)) return@failed
                performance.finish(performance.active("chat"), "답변 생성 실패", 0)
                val errorText = ChatMessages.Status.generationFailedWithModelHint(error)
                if (showInConversation) {
                    updateAssistantMessage(assistantMessageId, errorText, errorMetrics)
                    aiMemoryRepository.saveMessage(
                        id = assistantMessageId,
                        conversationId = conversationId,
                        role = "assistant",
                        text = errorText
                    )
                }
                updateState {
                    it.copy(
                        isGenerating = false,
                        isSavingMemo = false,
                        notice = if (!showInConversation) "메모 정리에 실패했습니다: $error" else it.notice
                    )
                }
                scheduleIdleMemoryProcessing()
            }
        )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            if (showInConversation) updateAssistantMessage(assistantMessageId, ChatMessages.Status.cancelled)
            updateState { it.copy(isGenerating = false, isSavingMemo = false) }
            throw cancelled
        }
    }

internal suspend fun ChatSession.appendSummaryToMemo(recordId: String, summary: String): Boolean {
        val record = historyRepository.getAllRecords().firstOrNull { it.id == recordId } ?: run {
            updateState { it.copy(notice = "선택한 기록을 찾지 못해 메모를 저장하지 못했습니다.") }
            return false
        }
        val dateLabel = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(Date(dependencies.epochMillis()))
        val updatedNote = ConversationMemoFormatter.append(record.note, summary, dateLabel)
        historyRepository.updateRecord(record.copy(note = updatedNote))
        check(historyRepository.getAllRecords().firstOrNull { it.id == recordId }?.note == updatedNote) {
            "History 메모 저장 결과를 확인할 수 없습니다."
        }
        updateState { it.copy(notice = "대화 정리를 선택한 기록의 메모에 저장했습니다.") }
        return true
    }

internal fun ChatSession.updateAssistantMessage(id: String, text: String, metrics: InferenceMetrics? = null,
    isHistorySelectionPrompt: Boolean = false) {
        updateState { state ->
            val updated = state.messages.map { msg ->
                if (msg.id == id) {
                    msg.copy(
                        text = text,
                        isHistorySelectionPrompt = isHistorySelectionPrompt,
                        metrics = metrics ?: msg.metrics
                    )
                } else msg
            }
            state.copy(messages = updated)
        }
    }

internal fun ChatSession.stopGeneration() {
        performance.finish(performance.active("chat"), "취소", 0)
        turns.cancel()
        updateState { state ->
            val updated = state.messages.map { msg ->
                if (msg.metrics?.isStreaming == true) {
                    msg.copy(metrics = msg.metrics.copy(isStreaming = false))
                } else msg
            }
            state.copy(messages = updated, isGenerating = false, isSavingMemo = false)
        }
    }

internal data class ProfileContextResult(val context: String?, val reason: String,
    val candidates: List<com.example.chatagent.feature.memory.profile.MemoryCandidateScore> = emptyList(),
    val includeTime: Boolean = false) {
    fun includedCandidates() = candidates.filter { candidate ->
        candidate.selected && context?.lines()?.contains(GraphMemoryRetriever.contextLine(candidate.entry, includeTime)) == true
    }

    fun onlyInjected(prompt: String): ProfileContextResult {
        val included = includedCandidates().filter { GraphMemoryRetriever.contextLine(it.entry, includeTime) in prompt }
        return copy(context = GraphMemoryRetriever.context(included.map { it.entry }, includeTime), candidates = included)
    }

    fun keep(current: List<com.example.chatagent.feature.memory.data.db.ProfileEntryEntity>): ProfileContextResult {
        val byId = current.associateBy { it.id }
        val kept = includedCandidates().mapNotNull { old ->
            byId[old.entry.id]?.takeIf { it.status in setOf("active", "stale") }
                ?.let { old.copy(entry = it, score = null, reason = "이전 선택 유지 · 재계산 생략",
                    hierarchyScore = null, rankingScore = null, hierarchyReason = null) }
        }
        return copy(context = GraphMemoryRetriever.context(kept.map { it.entry }, includeTime),
            reason = "Context Agent · 유지", candidates = kept)
    }
}

/** Runs under the turn's AI task gate, before preparing the answer model. */
internal suspend fun ChatSession.retrieveProfileContext(query: String, fields: Set<String>): ProfileContextResult {
    val result = try {
        val now = dependencies.epochMillis()
        val entries = GraphMemoryRetriever.candidates(aiMemoryRepository, historyRepository.getAllRecords(), now, fields)
        val embeddingFile = models.getEmbeddingModelFile()
        when {
            entries.isEmpty() -> ProfileContextResult(null, "검색할 L3 사실 0개 · 메모리 추출 필요")
            embeddingFile == null -> ProfileContextResult(null, "임베딩 모델 미설정")
            query.isBlank() -> ProfileContextResult(null, "검색 발화가 비어 있음")
            else -> {
                performance.phase(performance.active("chat"), "L3 그래프 기억 검색")
                modelSwitchCoordinator.withEmbeddingModel(uiState.value.activeModelFile, embeddingFile,
                    contextLength = MemorySearchQueryBuilder.EMBEDDING_CONTEXT_LENGTH) {
                    val model = com.example.chatagent.feature.chat.retrieval.embedding.LlamaTextEmbeddingModel(embeddingEngineManager)
                    var count = 0
                    var best: Double? = null
                    var scores = emptyList<com.example.chatagent.feature.memory.profile.MemoryCandidateScore>()
                    val selected = GraphMemoryRetriever.select(query, entries, now, model.cacheKey,
                        model::embedQuery, model::embedDocument, { candidates, score -> count = candidates; best = score },
                        onCandidates = { scores = it }, assignments = aiMemoryRepository.getTopicAssignments())
                    val context = GraphMemoryRetriever.context(selected, fields.any { it == "DATE" || it == "TIME" })
                    val score = best?.let { String.format(Locale.US, "%.3f", it) } ?: "유효 벡터 없음"
                    val reason = if (selected.isEmpty())
                        "검색 후보 ${count}개 · 최고 유사도 $score · 기준 ${RelevantProfileSelector.MIN_SIMILARITY} · 선택 0개"
                    else if (context == null) "선택 ${selected.size}개 · 기억 길이 제한으로 생략"
                    else "검색 후보 ${count}개 · 최고 유사도 $score · 선택 ${selected.size}개"
                    ProfileContextResult(context, reason, scores, fields.any { it == "DATE" || it == "TIME" })
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        ProfileContextResult(null, "임베딩 검색 실패 · ${error.javaClass.simpleName}: ${error.message.orEmpty().take(160)}")
    }
    com.example.chatagent.feature.chat.retrieval.SearchDebugLogger.d("Profile retrieval: ${result.reason}")
    return result
}
