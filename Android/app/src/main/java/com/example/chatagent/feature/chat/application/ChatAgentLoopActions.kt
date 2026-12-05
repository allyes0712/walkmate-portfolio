package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.chat.agent.*
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.HistoryContextLink
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.feature.chat.recommendation.*
import com.example.chatagent.feature.chat.retrieval.query.*
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.capability.ai.prompt.sanitizeLlmText
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

internal suspend fun ChatSession.runAgentLoopTurn(
    text: String, dialogue: List<QueryDialogueTurn>, userId: String, assistantId: String, conversationId: String
) {
    val trace = mutableListOf<QueryExtractionTrace>()
    var clearContext = false
    val initialState = "active=${conversationContext.activeHistoryIds}; manual=$manuallySelectedHistoryId"
    val result = ToolAgentLoop().run(text, dialogue, decide = { transcript ->
        val body = AgentLoopPromptBuilder.build(text, dialogue, initialState, transcript)
        val decision = if (body == null) QueryExtractionTrace("AgentLoop · 입력 예산", "", 
            JSONObject().put("tool", "ask_user").put("arguments", JSONObject().put("text",
                "도구 결과와 대화가 길어졌어요. 찾을 기록이나 조건을 조금 좁혀줄래요?")).toString(), true)
        else queryInterpretationCoordinator.agentLoopDecision(body)
        trace += decision
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastQueryTrace = trace.toList(),
            lastQueryText = text, lastQueryPrompt = decision.prompt, lastQueryRawResult = decision.rawResult,
            lastQueryStatus = "AGENT_LOOP_DECIDING")) }
        decision.rawResult
    }, execute = { call, observations ->
        clearContext = clearContext || call.action.clearContext
        performance.phase(performance.active("chat"), "AgentLoop · ${call.name} 실행")
        executeAgentTool(call, text, dialogue, observations)
    }, onValidation = { valid, reason ->
        val index = trace.indexOfLast { it.stage == "AgentLoop · 다음 행동" }
        if (index >= 0) trace[index] = trace[index].copy(parsed = valid)
        if (!valid) trace += QueryExtractionTrace("AgentLoop · 인자 검증 실패", "", reason.orEmpty(), false)
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastQueryTrace = trace.toList())) }
    }, onNormalization = { normalized ->
        trace += QueryExtractionTrace("AgentLoop · 호출 형식 정규화", "", normalized, true)
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastQueryTrace = trace.toList())) }
    }, onObservation = { name, raw ->
        trace += QueryExtractionTrace("AgentLoop · $name 결과", "", raw, true)
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastQueryTrace = trace.toList(),
            lastQueryStatus = "AGENT_LOOP_OBSERVED $name")) }
    })
    currentCoroutineContext().ensureActive()
    val answer = sanitizeLlmText(result.text)
    // Intermediate tools are read-only. Commit only after a terminal decision.
    val completed = result.status == "finish"
    val recommendation = result.observations.lastOrNull { it.routeId != null }
    val routeId = if (completed) recommendation?.routeId else null
    val focusedId = routeId ?: if (completed) result.observations.lastOrNull()?.historyIds?.singleOrNull() else null
    if (focusedId != null || (clearContext && completed)) {
        conversationContext = ConversationContext(activeHistoryIds = listOfNotNull(focusedId),
            focusStatus = if (focusedId == null) HistoryFocusStatus.GLOBAL else HistoryFocusStatus.CONFIRMED)
        manuallySelectedHistoryId = null
        aiMemoryRepository.updateConversationActiveHistory(conversationId, focusedId)
        updateState { it.copy(selectedHistoryId = focusedId) }
    }
    aiMemoryRepository.saveMessage(assistantId, conversationId, "assistant", answer)
    if (focusedId != null) {
        aiMemoryRepository.saveContextLinks(userId, listOf(HistoryContextLink(focusedId, "active", 1f)))
    }
    val domains = recommendation?.json?.optJSONArray("domains")?.let { array ->
        (0 until array.length()).map { array.getString(it) }
    }.orEmpty()
    val snapshot = routeId?.let { RecommendationSnapshot(domains, listOf(it)) }
    if (routeId != null) {
        aiMemoryRepository.saveContextLinks(assistantId, listOf(HistoryContextLink(routeId, "recommendation_route", 1f)))
        aiMemoryRepository.saveRecommendationEvent(assistantId, snapshot!!.encode())
    }
    aiMemoryRepository.enqueuePendingExtraction(conversationId, userId, focusedId, "user_message")
    updateAssistantMessage(assistantId, answer)
    updateState { state -> state.copy(isGenerating = false, messages = state.messages.map {
        if (it.id == assistantId) it.copy(routeHistoryId = routeId, recommendation = snapshot) else it
    }, memoryInspector = state.memoryInspector.copy(lastQueryTrace = trace.toList(),
        lastQueryStatus = "AGENT_LOOP_${result.status.uppercase()}", lastRequestExecution = "AGENT_LOOP_${result.status.uppercase()}")) }
    refreshMemoryInspector()
    performance.finish(performance.active("chat"), "AgentLoop · ${result.status}",
        if (result.status in setOf("finish", "ask_user")) 1 else 0)
}

internal suspend fun ChatSession.executeAgentTool(
    call: AgentToolCall, text: String, dialogue: List<QueryDialogueTurn>, observations: List<AgentObservation>
): AgentObservation {
    fun response(status: String, message: String) = AgentObservation(JSONObject().put("status", status).put("message", message))
    if (!uiState.value.historyEnabled) return response("needs_clarification", "기록 연동이 꺼져 있습니다. 기록 사용을 요청하세요.")
    val query = call.action.query
    if (call.name != "recommend") {
        val sources = dialogue + observations.map { QueryDialogueTurn(false, it.json.toString()) }
        val retrieval = retrieveChatHistory(text, sources, QueryExtractionResult(query))
        val matchedIds = retrieval.exactOutputHistoryIds ?: retrieval.historyIds
        val ids = matchedIds.take(3)
        val records = retrieval.records.filter { it.id in ids }
        val json = JSONObject().put("status", if (records.isEmpty() && retrieval.requestExecution.directAnswer == null) "no_match" else "ok")
            .put("returned_count", records.size).put("truncated", matchedIds.size > records.size)
            .put("records", JSONArray(records.map { record ->
                if (query.request.type in setOf("aggregate", "exists")) JSONObject().put("id", record.id)
                else JSONObject()
                .put("id", record.id).put("timestamp", record.timestamp).put("location", record.locationAddress.take(100))
                .put("note", record.note.take(100)).put("media", record.mediaTitle.take(160))
                .put("playlist", JSONArray(record.playlist.take(3).map { "${it.title} — ${it.artist}" }))
                .put("weather", record.weatherSummary.take(160)).put("distance_m", record.walkDistanceMeters)
                .put("duration_s", record.walkDurationSeconds) }))
            .put("answer", retrieval.requestExecution.directAnswer ?: "")
            .put("date_evidence", JSONArray(query.dateEvidence))
            .put("time_evidence", JSONArray(query.timeEvidence))
            .put("scope", retrieval.requestExecution.debug.take(160))
        return AgentObservation(json, records.map { it.id })
    }
    val knownIds = observations.flatMap { it.historyIds }.toSet()
    fun ids(key: String): List<String>? {
        if (!call.arguments.has(key)) return emptyList()
        val array = call.arguments.optJSONArray(key) ?: return null
        return (0 until array.length()).map { array.optString(it) }.takeIf { it.all(knownIds::contains) }
    }
    val requestedIds = ids("history_ids") ?: return response("invalid_arguments", "history_ids는 이전 도구가 반환한 ID만 허용됩니다.")
    val exclusions = ids("exclude_history_ids") ?: return response("invalid_arguments", "exclude_history_ids는 이전 도구가 반환한 ID만 허용됩니다.")
    val reference = call.arguments.optString("reference_history_id").takeIf { it.isNotBlank() }
    if (reference != null && reference !in knownIds) return response("invalid_arguments", "먼저 기준 기록을 검색하세요.")
    val consumedDates = observations.filter { it.historyIds.isNotEmpty() }.flatMap { observation ->
        observation.json.optJSONArray("date_evidence")?.let { array -> (0 until array.length()).map { array.getString(it) } }.orEmpty()
    }.toSet()
    val explicit = MinimalTemporalExtractor.extract(text)
    val dates = query.dateEvidence + explicit.dateEvidence.filterNot { it in consumedDates }
    if (dates.any { it !in setOf("오늘", "현재", "지금") } ||
        (query.timeEvidence + explicit.timeEvidence).any { it !in setOf("현재", "지금") }) {
        return response("needs_clarification", "추천은 현재 위치·날씨 기준만 지원합니다. 현재 기준으로 추천해도 될지 물어보세요.")
    }
    if (query.recommend.action != "NEW" || query.conditions.any { it.field !in setOf("LOCATION", "ACTIVITY") })
        return response("needs_clarification", "이 실험 도구는 새 추천과 장소 조건만 지원합니다. 지원하지 않는 조건을 버리지 말고 확인하세요.")
    val domains = RecommendationService.domains(query.recommend.domains)
    RecommendationService.clarification(query.recommend.domains, dependencies.characterMessages())?.let {
        return response("needs_clarification", it)
    }
    val allRecords = historyRepository.getAllRecords()
    var records = if (call.arguments.has("history_ids")) allRecords.filter { it.id in requestedIds } else allRecords
    val locations = query.conditions.filter { it.field == "LOCATION" }
    if (locations.isNotEmpty()) {
        val matches = historyRepository.searchFieldConditionMatches(records.map { it.id }, locations)
        records = records.filter { record -> locations.all { record.id in matches[it].orEmpty() } }
    }
    if (reference != null) {
        val source = allRecords.firstOrNull { it.id == reference }
            ?: return response("no_match", "기준 기록이 삭제됐습니다.")
        if (domains != setOf(RecommendationDomain.ROUTE) || source.locationAddress.isBlank() || source.walkDistanceMeters <= 0)
            return response("needs_clarification", "비슷한 경로 비교에는 주소와 거리가 있는 산책 기록이 필요합니다.")
        records = records.filter { it.locationAddress == source.locationAddress &&
            it.walkDistanceMeters in source.walkDistanceMeters * 0.5f..source.walkDistanceMeters * 1.5f }
    }
    val context = dependencies.recommendationContext()
    val music = if (RecommendationDomain.MUSIC in domains) dependencies.recommendationMusic(records.map { it.id }) else emptyList()
    val route = if (RecommendationDomain.ROUTE in domains) WalkRecommendationPlanner.recommend(
        records, music, context, (exclusions + listOfNotNull(reference)).toSet(), messages = dependencies.characterMessages()
    ) else null
    val answer = RecommendationService.build(domains, records, music, context, route, messages = dependencies.characterMessages())
    val json = JSONObject().put("status", if (RecommendationDomain.ROUTE in domains && route == null) "no_match" else "ok")
        .put("domains", JSONArray(query.recommend.domains)).put("answer", answer.text.take(1200))
        .put("route_id", route?.history?.id ?: JSONObject.NULL)
        .put("basis", if (reference == null) "현재 위치와 날씨" else "동일 주소, 기준 거리의 0.5~1.5배, 기존 경로 제외; 현재 날씨로 순위 결정")
    return AgentObservation(json, listOfNotNull(route?.history?.id), route?.history?.id)
}
