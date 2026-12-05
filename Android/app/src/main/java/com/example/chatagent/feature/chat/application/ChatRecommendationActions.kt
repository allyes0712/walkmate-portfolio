package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.ai.prompt.sanitizeLlmText

import com.example.chatagent.feature.chat.domain.ChatMessages

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.HistoryContextLink
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.feature.chat.recommendation.RecommendationService
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.RecommendationProfileSelector
import com.example.chatagent.feature.chat.recommendation.RecommendationResponseData
import com.example.chatagent.feature.chat.recommendation.RecommendedSong
import com.example.chatagent.feature.chat.recommendation.WalkRecommendation
import com.example.chatagent.feature.chat.recommendation.WeatherPerceptionSelector
import com.example.chatagent.feature.chat.recommendation.LinkedRouteFeedbackSelector
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.feature.memory.domain.withLinkedHistoryTargets
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.recommendation.WalkRecommendationPlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.util.UUID

internal fun ChatSession.recommendWalk() {
    if (dependencies.gate.isBusy || uiState.value.isGenerating || uiState.value.isMemoryProcessing ||
        uiState.value.memoryInspector.embeddingBusy) {
        updateState { it.copy(notice = ChatMessages.Status.waitForRecommendationTask) }
        return
    }
    if (!uiState.value.historyEnabled) {
        updateState { it.copy(notice = ChatMessages.Status.enableHistoryForWalk) }
        return
    }
    cancelIdleMemoryProcessing()
    val userId = "user_${UUID.randomUUID()}"
    val assistantId = "assistant_${UUID.randomUUID()}"
    val conversationId = currentConversationId
    val request = "현재 위치와 날씨에 맞는 산책 경로와 노래를 추천해줘."
    updateState { it.copy(isGenerating = true, memoryInspector = it.memoryInspector.copy(
        lastQueryText = request, lastQueryPrompt = "", lastQueryRawResult = "",
        lastExtractedSearchQuery = null, lastQueryTrace = emptyList(),
        lastQueryStatus = "RECOMMEND_SHORTCUT · 추천 버튼: LLM 발화해석 생략",
        lastInjectedProfile = "", lastMemorySearchDebug = "", lastInjectedProfileSource = ""
    ), messages = it.messages + listOf(
        ChatMessage(id = userId, text = request, isUser = true, timestamp = currentTimeString()),
        ChatMessage(id = assistantId, text = ChatMessages.Status.recommendationChecking, isUser = false, timestamp = currentTimeString())
    )) }
    launchTurn {
        try {
            completeRecommendation(
                listOf("ROUTE", "MUSIC", "OUTFIT"), request, userId, assistantId, conversationId
            )
        } catch (cancelled: CancellationException) {
            updateAssistantMessage(assistantId, ChatMessages.Status.recommendationCancelled)
            throw cancelled
        } catch (_: Exception) {
            updateAssistantMessage(assistantId, ChatMessages.Status.recommendationFailed)
        } finally {
            if (uiState.value.messages.lastOrNull()?.id == assistantId) {
                updateState { it.copy(isGenerating = false) }
                scheduleIdleMemoryProcessing()
            }
        }
    }
}

/** Skip interpretation failures; a completed unrelated assistant turn ends the chain. */
internal fun ChatSession.previousRecommendation(): ChatMessage? {
    val messages = uiState.value.messages
    val lastUser = messages.indexOfLast { it.isUser }
    return messages.take(lastUser.coerceAtLeast(0)).lastOrNull { !it.isUser && !it.preservesRecommendationContext }
        ?.takeIf { it.recommendation != null }
}

/** Shared by the home shortcut and interpreted natural-language requests. */
internal suspend fun ChatSession.completeRecommendation(
    fields: List<String>, request: String, userId: String, assistantId: String,
    conversationId: String, query: ExtractedSearchQuery? = null
) {
    updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
        lastInjectedProfile = "", lastMemorySearchDebug = "", lastInjectedProfileSource = ""
    )) }
    val requestedAction = query?.recommend?.action ?: "NEW"
    val sentiment = query?.recommend?.sentiment ?: "NONE"
    // Language understanding belongs to the LLM; execution only consumes its structured output.
    val action = if (requestedAction == "FEEDBACK") when (sentiment) {
        "POSITIVE" -> "ACCEPT"
        "NEGATIVE" -> "REJECT"
        else -> "FEEDBACK"
    } else requestedAction
    val feedback = action != "NEW"
    val previous = if (feedback) previousRecommendation() else null
    val prior = previous?.recommendation
    val effectiveFields = if (feedback && fields.isEmpty()) prior?.domains.orEmpty() else fields
    val domains = RecommendationService.domains(effectiveFields)
    val validEvidence = query?.recommend?.evidence?.let { it.isNotBlank() && request.contains(it) } == true
    val validSentiment = sentiment in setOf("NONE", "POSITIVE", "NEGATIVE", "NEUTRAL", "MIXED")
    aiMemoryRepository.ensureConversation(conversationId, conversationContext.activeHistoryIds.firstOrNull())
    aiMemoryRepository.saveMessage(userId, conversationId, "user", request)
    if (feedback && prior != null && validEvidence &&
        RecommendationDomain.ROUTE in domains && effectiveFields.all { it in prior.domains }) {
        // Preserve feedback about the previously displayed route, even when the next answer changes it.
        aiMemoryRepository.saveMessageEntityLinks(userId, prior.routeIds.map { historyId ->
            com.example.chatagent.feature.memory.extraction.RouteUtteranceResolver.forHistory(
                historyId, query!!.recommend!!.evidence)
        })
        enqueueTurnMemory(conversationId, userId,
            prior.routeIds.singleOrNull(), "user_message")
    }
    var explanation = when {
        !validSentiment -> dependencies.characterMessages().recommendation.clarifyFeeling
        feedback && prior == null -> dependencies.characterMessages().recommendation.noPreviousRecommendation
        action !in setOf("NEW", "FEEDBACK", "ALTERNATIVE", "ACCEPT", "REJECT", "CLOSER", "SHORTER", "REFINE") -> dependencies.characterMessages().recommendation.clarifyChange
        feedback && !validEvidence -> dependencies.characterMessages().recommendation.clarifyChange
        feedback && effectiveFields.any { it !in prior!!.domains } -> dependencies.characterMessages().recommendation.newDomainRequired
        feedback && fields.isEmpty() && effectiveFields.size > 1 && action !in setOf("ACCEPT", "FEEDBACK") -> dependencies.characterMessages().recommendation.clarifyChangeDomain
        action in setOf("CLOSER", "SHORTER") && domains != setOf(RecommendationDomain.ROUTE) -> dependencies.characterMessages().recommendation.routeConditionRequired
        action == "REFINE" || (feedback && action !in setOf("ACCEPT", "FEEDBACK") && RecommendationDomain.OUTFIT in domains) -> dependencies.characterMessages().recommendation.unsupportedRefinement
        else -> RecommendationService.clarification(effectiveFields, dependencies.characterMessages())
    }
    var snapshot = prior
    val excludedRoutes = prior?.excludedRouteIds.orEmpty().toMutableSet()
    val excludedSongs = prior?.excludedSongKeys.orEmpty().toMutableSet()
    if (feedback && action !in setOf("ACCEPT", "FEEDBACK")) {
        if (RecommendationDomain.ROUTE in domains) excludedRoutes += prior?.routeIds.orEmpty()
        if (RecommendationDomain.MUSIC in domains) excludedSongs += prior?.songKeys.orEmpty()
    }
    if (explanation == null && !uiState.value.historyEnabled && domains.any { it != RecommendationDomain.OUTFIT }) {
        explanation = dependencies.characterMessages().recommendation.enableHistory
    }
    // Preserve explicit current-turn dates even when tool arguments omit them. Do not
    // re-read older dialogue here: acceptance of "current conditions" must not revive tomorrow.
    val explicitTemporal = com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor.extract(request)
    // Do not silently use today's weather for another date or ignore an unsupported preference.
    if (explanation == null && query != null && (
        (query.dateEvidence + explicitTemporal.dateEvidence).any { it.trim() !in setOf("오늘", "지금", "현재") } ||
        (query.timeEvidence + explicitTemporal.timeEvidence).any { it.trim() !in setOf("지금", "현재") } ||
        query.conditions.any { it.field !in setOf("LOCATION", "ACTIVITY") && !it.referenceOnly }
    )) explanation = dependencies.characterMessages().recommendation.currentConditionsOnly
    var answerHistoryId: String? = null
    val answer = explanation ?: if (action == "ACCEPT") {
        snapshot = prior?.copy(action = requestedAction, sentiment = sentiment, parentMessageId = previous?.id)
        dependencies.characterMessages().recommendation.accepted
    } else if (action == "FEEDBACK") {
        snapshot = prior?.copy(action = requestedAction, sentiment = sentiment, parentMessageId = previous?.id)
        dependencies.characterMessages().recommendation.feedbackSaved
    } else run {
        updateAssistantMessage(assistantId, ChatMessages.Status.recommendationSelecting)
        val context = dependencies.recommendationContext()
        currentCoroutineContext().ensureActive()
        val allRecords = historyRepository.getAllRecords()
        var records = if (domains.any { it != RecommendationDomain.OUTFIT }) allRecords else emptyList()
        val explicitLocations = query?.conditions.orEmpty().filter { it.field == "LOCATION" && !it.referenceOnly }
        val locations = explicitLocations.ifEmpty {
            prior?.locationValues.orEmpty().map { QueryCondition("LOCATION", it, it) }
        }
        var maxRouteMeters = prior?.maxRouteMeters
        var closerThanRouteId = prior?.closerThanRouteId
        if (action == "SHORTER") {
            val distance = records.find { it.id == prior?.routeIds?.firstOrNull() }?.walkDistanceMeters
            if (distance == null || distance <= 0) return@run dependencies.characterMessages().recommendation.unknownPreviousLength
            maxRouteMeters = minOf(maxRouteMeters ?: Double.POSITIVE_INFINITY, distance.toDouble())
        }
        if (action == "CLOSER") {
            if (context.latitude == null || context.longitude == null) return@run dependencies.characterMessages().recommendation.unknownCurrentLocation
            closerThanRouteId = prior?.routeIds?.firstOrNull()
            if (closerThanRouteId == null) return@run dependencies.characterMessages().recommendation.noPreviousRoute
        }
        if (locations.isNotEmpty()) {
            if (domains == setOf(RecommendationDomain.OUTFIT)) {
                return@run dependencies.characterMessages().recommendation.unsupportedOutfitLocation
            }
            val matches = historyRepository.searchFieldConditionMatches(records.map { it.id }, locations)
            records = records.filter { record -> locations.all { record.id in matches[it].orEmpty() } }
            if (records.isEmpty()) return@run dependencies.characterMessages().recommendation.noLocationRecords
        }
        val music = if (RecommendationDomain.MUSIC in domains)
            dependencies.recommendationMusic(records.filter { it.isWalkRecord }.map { it.id }).filter {
                RecommendationSnapshot.songKey(it.title, it.artist) !in excludedSongs
            } else emptyList()
        val managesProfile = uiState.value.historySearchMode == com.example.chatagent.feature.chat.retrieval.HistorySearchMode.CONTEXT_AGENT
        val profileEntries = if (managesProfile) contextAgentProfile?.candidates.orEmpty()
            .filter { it.selected }.map { it.entry } else aiMemoryRepository.getProfileEntries()
        val selectedClaimIds = com.example.chatagent.feature.memory.profile.ProfileTimestampRecovery.sourceClaimIds(profileEntries).toSet()
        val fieldRecords = if (uiState.value.historyEnabled)
            aiMemoryRepository.getProfileFieldRecords().filter { !managesProfile || it.id in selectedClaimIds }.withLinkedHistoryTargets(allRecords)
        else emptyList()
        val route = if (RecommendationDomain.ROUTE in domains) withContext(Dispatchers.Default) {
            WalkRecommendationPlanner.recommend(records, music, context, excludedRoutes, maxRouteMeters,
                closerThanRouteId, dependencies.characterMessages(), fieldRecords)
        } else null
        val memories = route?.history?.id?.let { id ->
            aiMemoryRepository.getAtomicClaimsForHistory(id).take(2).map { it.expression }
        }.orEmpty()
        // 현재 옷차림을 묻는 경우, 모델 입력에도 다른 기온의 프로필·필드 기록이 섞이지 않게 한다.
        val outfitRequest = RecommendationDomain.OUTFIT in domains
        val profile = RecommendationProfileSelector.select(domains,
            profileEntries.filter { !outfitRequest || WeatherPerceptionSelector.matchesOutfitTemperature(it.statement, context.temperature) },
            dependencies.epochMillis(), fieldRecords.filter {
                !outfitRequest || it.field != "WEATHER" || WeatherPerceptionSelector.matchesOutfitTemperature(
                    it.expression + " " + it.fieldValue, context.temperature, it.linkedHistoryTemperatureC)
            })
        val weatherPerceptions = if (uiState.value.historyEnabled) WeatherPerceptionSelector.select(
            // 일회성 착용 경험도 기온으로 검색한다. 이 기억에는 프로필 근거 ID가 없을 수 있다.
            aiMemoryRepository.getRecentWeatherFieldRecords(), allRecords, context, domains)
        else emptyList()
        val routeHistoryIds = route?.let { (listOf(it.history.id) + it.relatedHistoryIds).distinct() }.orEmpty()
        val linkedRouteFeedback = if (uiState.value.historyEnabled && routeHistoryIds.isNotEmpty())
            LinkedRouteFeedbackSelector.select(
                aiMemoryRepository.getRouteFieldRecordsForHistories(routeHistoryIds), routeHistoryIds, context.checkedAt)
        else emptyList()
        val outfitExperiences = weatherPerceptions.filter { it.mentionsOutfit && RecommendationDomain.OUTFIT in domains }
        val result = withContext(Dispatchers.Default) {
            RecommendationService.build(domains, records, music, context, route, memories, profile,
                alternative = feedback, messages = dependencies.characterMessages(), fieldRecords = fieldRecords,
                outfitExperiences = outfitExperiences)
        }
        answerHistoryId = result.historyId
        snapshot = RecommendationSnapshot(effectiveFields,
            route?.let { listOf(it.history.id) + it.relatedHistoryIds.filterNot { id -> id == it.history.id } }
                ?: if (feedback) prior?.routeIds.orEmpty() else emptyList(),
            result.songs.map { RecommendationSnapshot.songKey(it.title, it.artist) }
                .ifEmpty { if (feedback) prior?.songKeys.orEmpty() else emptyList() },
            excludedRoutes.toList(), excludedSongs.toList(), locations.map { it.value }, action, previous?.id,
            maxRouteMeters, closerThanRouteId, sentiment)
        val text = result.text
        // 착용 경험이 있는 옷차림 단독 요청은 원문과 비교 조언을 함께 보존한다.
        if (domains == setOf(RecommendationDomain.OUTFIT) && outfitExperiences.isNotEmpty()) return@run text
        val generated = generateRecommendationAnswer(
            RecommendationResponseData.build(request, domains, context, route, result.songs, memories,
                profile, weatherPerceptions, linkedRouteFeedback, action, allRecords),
            route, result.songs
        )
        generated ?: if (feedback && (route != null || result.songs.isNotEmpty()))
            dependencies.characterMessages().recommendation.feedbackApplied(text) else text
    }
    currentCoroutineContext().ensureActive()
    performance.phase(performance.active("chat"), "답변 저장 / 후처리")
    aiMemoryRepository.saveMessage(assistantId, conversationId, "assistant", answer)
    snapshot?.let {
        aiMemoryRepository.saveRecommendationEvent(assistantId, it.encode())
        if (feedback && prior != null && validEvidence && validSentiment) {
            // Feedback describes the result the user saw, not the replacement produced afterward.
            aiMemoryRepository.saveRecommendationEvent(userId,
                prior.copy(domains = effectiveFields, action = requestedAction, sentiment = sentiment,
                    parentMessageId = previous?.id).encode())
        }
    }
    answerHistoryId?.let { historyId ->
        aiMemoryRepository.deletePendingHistorySelection(conversationId)
        aiMemoryRepository.updateConversationActiveHistory(conversationId, historyId)
        aiMemoryRepository.saveContextLinks(assistantId, listOf(
            HistoryContextLink(historyId, "active", 1f),
            HistoryContextLink(historyId, "recommendation_route", 1f)
        ))
        pendingCandidateSelection = null
        conversationContext = ConversationContext(activeHistoryIds = listOf(historyId), focusStatus = HistoryFocusStatus.CONFIRMED)
        manuallySelectedHistoryId = null
        updateState { it.copy(selectedHistoryId = historyId, showExtendedCandidateCards = false) }
    }
    updateAssistantMessage(assistantId, answer)
    updateState { state -> state.copy(isGenerating = false, messages = state.messages.map { message ->
        if (message.id == assistantId) message.copy(routeHistoryId = answerHistoryId, recommendation = snapshot) else message
    }) }
    refreshMemoryInspector()
}

/** Candidate selection is fixed; the model writes the complete user-facing response. */
private suspend fun ChatSession.generateRecommendationAnswer(
    data: String, route: WalkRecommendation?, songs: List<RecommendedSong>
): String? {
    val model = uiState.value.activeModelFile ?: models.getConversationModelFile() ?: return null
    performance.phase(performance.active("chat"), "답변 모델 준비 (추천)")
    val loaded = try { ensureConversationModelLoaded().isSuccess }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
    if (!loaded) return null
    performance.phase(performance.active("chat"), "답변 프롬프트 구성 (추천)")
    val prompt = PromptRepository.render("retrieval/recommendation_response", mapOf(
        "RECOMMENDATION_DATA" to data
    ))
    val formatted = PromptTemplateHelper.formatPrompt(prompt, enableContextualFollowUp = false,
        systemPrompt = com.example.chatagent.feature.chat.prompt.ChatPromptPolicy.withCharacter(
            dependencies.characterStylePrompt(),
            basePolicy = "확인된 추천 데이터만 사용해 친근하고 가벼운 반말로 자연스러운 한국어 답변을 작성하세요. 사용자가 존댓말을 사용해도 반말을 유지하세요."
        ),
        modelName = model.absolutePath)
    val injectedProfile = runCatching { org.json.JSONObject(data).getJSONObject("profile").toString(2) }
        .getOrDefault("{}")
    updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
        lastInjectedProfile = injectedProfile, lastInjectedProfileSource = "추천 응답"
    )) }
    var answer: String? = null
    try {
        performance.phase(performance.active("chat"), "답변 생성 (추천)")
        generationCoordinator.generateAwait(formatted,
            onUpdate = { _, _ -> },
            onDone = { response, _ -> answer = sanitizeLlmText(response).trim().takeIf { it.isNotBlank() } },
            onError = { _, _ -> })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        return null
    }
    performance.phase(performance.active("chat"), "추천 답변 검증")
    val generated = answer ?: return null
    if (route?.history?.locationAddress?.isNotBlank() == true &&
        !generated.contains(route.history.locationAddress)) return null
    if (songs.any { !generated.contains(it.title) }) return null
    return generated
}
