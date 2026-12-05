package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.chat.retrieval.ContextualRetrieveGate
import com.example.chatagent.feature.chat.retrieval.HistoryRequestExecution
import com.example.chatagent.feature.chat.retrieval.HistoryRequestExecutor
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.SearchDebugLogger
import com.example.chatagent.feature.chat.retrieval.condition.LocationConditionScope
import com.example.chatagent.feature.chat.retrieval.condition.SearchConditionNormalizer
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalInterpretation
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import com.example.chatagent.feature.chat.retrieval.buildSqlFallbackCandidates
import com.example.chatagent.feature.chat.retrieval.buildRecencyOrderedCandidates
import com.example.chatagent.feature.chat.retrieval.shouldSkipWeatherEmbeddingForSqlIntersection
import com.example.chatagent.feature.chat.retrieval.scopeTemporalCandidates
import com.example.chatagent.feature.chat.retrieval.shouldLimitRecentCandidates
import java.util.Locale
import kotlinx.coroutines.flow.update

internal class QueryInterpretationFailure : IllegalStateException("발화를 해석하지 못했어요. 잠시 후 다시 보내주세요.")

internal data class ChatRetrieval(
    val records: List<com.example.chatagent.feature.history.domain.HistoryItem>,
    val historyIds: List<String>,
    val evidence: String?,
    val requestedOutputs: List<String> = emptyList(),
    /** null이면 기존 검색, 빈 목록이면 검증된 SQL 결과 0건. */
    val exactOutputHistoryIds: List<String>? = null,
    /** true이면 빈 결과를 날짜 조건 없는 전체 History fallback으로 해석하면 안 된다. */
    val hardTemporalConstraintApplied: Boolean = false,
    /** An unmatched explicit location must not fall back to a previous/unrelated episode. */
    val hardLocationConstraintApplied: Boolean = false,
    /** A unique, structured History match for a conversational experience statement. */
    val conversationLinkedHistoryId: String? = null,
    val requestExecution: HistoryRequestExecution = HistoryRequestExecution(HistoryRequestType.RETRIEVE),
    val extractedQuery: ExtractedSearchQuery? = null
)

/** Query interpretation, candidate narrowing and fallback policy; no message persistence. */
internal suspend fun ChatSession.retrieveChatHistory(
    trimmed: String,
    recentDialogue: List<com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn> = emptyList(),
    suppliedQuery: com.example.chatagent.feature.chat.retrieval.query.QueryExtractionResult? = null,
    contextPlan: com.example.chatagent.feature.chat.agent.ContextAgentPlan? = null
): ChatRetrieval {
    updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
        lastQueryText = trimmed, lastQueryTrace = emptyList(), lastExtractedSearchQuery = null,
        lastQueryPrompt = "", lastQueryRawResult = "", lastQueryStatus = "EXTRACTING"
    )) }
    val allRecords = historyRepository.getAllRecords()
    val selectedHistoryId = manuallySelectedHistoryId?.takeIf { historyId ->
        uiState.value.historyEnabled && uiState.value.selectedHistoryId == historyId &&
            historyId in conversationContext.activeHistoryIds && allRecords.any { it.id == historyId }
    }
    if (selectedHistoryId != null && suppliedQuery == null && uiState.value.historySearchMode != HistorySearchMode.CONTEXT_AGENT) {
        val execution = HistoryRequestExecution(
            type = HistoryRequestType.CONVERSATION,
            routedHistoryIds = listOf(selectedHistoryId),
            matchedHistoryIds = listOf(selectedHistoryId),
            debug = "type=CONVERSATION bypass=QUERY_EXTRACTOR_TEMPORAL_SEARCH reason=MANUAL_HISTORY_SELECTION"
        )
        updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
            lastQueryStatus = execution.debug,
            lastRequestExecution = execution.debug,
            retrievedHistoryIds = listOf(selectedHistoryId),
            lastRequestMatchedIds = listOf(selectedHistoryId),
            lastTemporalSqlApplied = false,
            lastSqlMatched = false,
            lastFieldSqlMatches = emptyList(),
            lastHybridCandidates = emptyList(),
            lastSemanticResults = emptyList(),
            lastEmbeddingSearchAttempted = false
        )) }
        return ChatRetrieval(
            records = allRecords,
            historyIds = listOf(selectedHistoryId),
            evidence = null,
            requestExecution = execution
        )
    }
    val selectedSearchMode = uiState.value.historySearchMode
    val toolAgent = suppliedQuery != null || selectedSearchMode in setOf(HistorySearchMode.TOOL_AGENT, HistorySearchMode.TOOL_AGENT_LOOP, HistorySearchMode.CONTEXT_AGENT)
    val hybridMode = toolAgent || selectedSearchMode == HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID
    // 모든 검색 경로에서 원문의 명시적 시간 단서를 먼저 보존한다.
    // QExtractor가 "방금"을 "최근"으로 바꾸거나 누락해도 원문 evidence가 우선한다.
    val deterministicTemporalEvidence = MinimalTemporalExtractor.extract(trimmed)
    val legacyTemporalEvidence = if (selectedSearchMode == HistorySearchMode.TEMPORAL_EMBEDDING) {
        deterministicTemporalEvidence
    } else null
    performance.phase(performance.active("chat"), "추출기 모델 준비")
    var extractedSearchQuery = suppliedQuery ?: if (hybridMode) {
        cancellableResult {
            queryInterpretationCoordinator.extract(
                text = trimmed,
                historyEnabled = uiState.value.historyEnabled,
                contextSelected = conversationContext.activeHistoryIds.isNotEmpty(),
                recommendationContext = previousRecommendation()?.recommendation?.interpretationContext() ?: "없음",
                toolAgent = toolAgent,
                dialogueContext = buildString {
                    appendLine("active=${conversationContext.activeHistoryIds}; candidates=${conversationContext.candidateHistoryIds}")
                    appendLine("subjects=${conversationContext.activeEntities.map { it.label }}")
                },
                recentDialogue = recentDialogue
            )
        }.onFailure { error ->
            updateState { it.copy(notice = "QExtractor를 건너뜁니다: ${error.message ?: "오류"}") }
        }.getOrNull()
    } else null
    if (contextPlan?.history == com.example.chatagent.feature.chat.agent.ContextAction.SEARCH) {
        val result = extractedSearchQuery
        val query = result?.query
        if (query?.request?.type == "conversation") {
            extractedSearchQuery = result.copy(query = query.copy(request = query.request.copy(type = "retrieve")))
        }
    }
    updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
        lastQueryTrace = extractedSearchQuery?.trace.orEmpty()
    )) }
    if (hybridMode) {
        SearchDebugLogger.d("QExtractor raw=${extractedSearchQuery?.rawResult.orEmpty().replace('\n', ' ')}")
        SearchDebugLogger.d("QExtractor parsed=${extractedSearchQuery?.query}")
    }
    if (hybridMode && uiState.value.historyEnabled && extractedSearchQuery?.query == null) {
        updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
            lastQueryText = trimmed,
            lastQueryPrompt = extractedSearchQuery?.prompt.orEmpty(),
            lastQueryRawResult = extractedSearchQuery?.rawResult.orEmpty(),
            lastExtractedSearchQuery = null,
            lastQueryStatus = "QUERY_EXTRACTION_FAILED",
            lastRequestExecution = "QUERY_EXTRACTION_FAILED",
            retrievedHistoryIds = emptyList(),
            lastEmbeddingSearchAttempted = false
        )) }
        throw QueryInterpretationFailure()
    }
    if (extractedSearchQuery?.clearContext == true && selectedSearchMode != HistorySearchMode.CONTEXT_AGENT) {
        conversationContext = com.example.chatagent.feature.chat.context.ConversationContext()
        updateState { it.copy(selectedHistoryId = null) }
    }
    performance.phase(performance.active("chat"), "기록 조회 / 요청 분류")
    // Only model-selected temporal evidence is validated against dialogue; do not extract
    // every old date into the new request. Current explicit temporal evidence remains primary.
    val temporalSourceText = if (toolAgent && extractedSearchQuery?.clearContext != true)
        (recentDialogue.map { it.text } + trimmed).joinToString("\n") else trimmed
    val extractedRequestType = extractedSearchQuery?.query?.request?.type
        ?.let(HistoryRequestType::from)
    if (extractedRequestType == HistoryRequestType.RECOMMEND) {
        val execution = HistoryRequestExecution(HistoryRequestType.RECOMMEND,
            debug = "type=RECOMMEND domains=${extractedSearchQuery.query?.recommend?.domains} bypass=TEMPORAL_SQL_EMBEDDING")
        updateState { state -> state.copy(memoryInspector = state.memoryInspector.copy(
            lastQueryText = trimmed,
            lastQueryPrompt = extractedSearchQuery.prompt,
            lastQueryRawResult = extractedSearchQuery.rawResult,
            lastExtractedSearchQuery = extractedSearchQuery.query,
            lastQueryStatus = execution.debug,
            lastRequestExecution = execution.debug,
            retrievedHistoryIds = emptyList(),
            lastRequestMatchedIds = emptyList(),
            lastEmbeddingSearchAttempted = false,
            lastSqlMatched = false,
            lastTemporalSqlApplied = false,
            lastTemporalSqlCandidateCount = null,
            lastFieldSqlMatches = emptyList(),
            lastHybridCandidates = emptyList(),
            lastSemanticResults = emptyList()
        )) }
        return ChatRetrieval(allRecords, emptyList(), null, requestExecution = execution,
            extractedQuery = extractedSearchQuery.query)
    }
    // Agent already chose a validated tool using recent dialogue. The legacy lexical
    // guard must not override that choice (including typo/elliptical lookup requests).
    val guardedRetrieveAsConversation = !toolAgent && extractedRequestType?.let { requestType ->
        ContextualRetrieveGate.shouldKeepActiveAsConversation(
            userMessage = trimmed,
            requestType = requestType,
            activeHistoryIds = conversationContext.activeHistoryIds
        )
    } == true

    // 일반 대화는 현재 context를 이어간다. 다만 명시적 날짜와 구조화된 활동
    // 조건이 유일한 History를 가리키면 그 기록에 발화를 연결한다.
    if (hybridMode && (extractedRequestType == HistoryRequestType.CONVERSATION || guardedRetrieveAsConversation)) {
        val activeIds = conversationContext.activeHistoryIds
            .filter { activeId -> allRecords.any { it.id == activeId } }
        val manuallySelected = manuallySelectedHistoryId?.let { historyId ->
            historyId in activeIds && uiState.value.selectedHistoryId == historyId
        } == true
        val query = extractedSearchQuery?.query
        val activityConditions = if (extractedRequestType == HistoryRequestType.CONVERSATION)
            query?.conditions.orEmpty().filter { it.field.equals("ACTIVITY", ignoreCase = true) }
        else emptyList()
        val linkedHistoryId = if (!manuallySelected && activityConditions.isNotEmpty()) {
            val evidence = deterministicTemporalEvidence.merge(
                query?.let { QueryExtractor.validatedTemporalEvidence(it, temporalSourceText) } ?: TemporalEvidence())
            val lexical = com.example.chatagent.feature.chat.retrieval.temporal.DayPartLexicalResolver.preprocess(evidence)
            val temporal = TemporalQueryResolver.resolve(emptyList(), lexical)
            if (temporal.hardStartTimestamp != null && temporal.hardEndTimestamp != null &&
                !temporal.conflict && lexical.remainingDateEvidence.isEmpty()) {
                val datedIds = allRecords.filter { temporal.matchesTimestamp(it.timestamp) }.map { it.id }
                if (datedIds.isEmpty()) null else {
                    val matches = historyRepository.searchFieldConditionMatches(datedIds, activityConditions)
                    datedIds.filter { id -> activityConditions.all { id in matches[it].orEmpty() } }.singleOrNull()
                }
            } else null
        } else null
        val routedIds = linkedHistoryId?.let(::listOf) ?: activeIds
        val bypassReason = if (guardedRetrieveAsConversation) {
            "ACTIVE_CONTEXT_RETRIEVE_GUARD"
        } else if (linkedHistoryId != null) {
            "STRUCTURED_CONVERSATION_HISTORY_LINK"
        } else {
            "QEXTRACTOR_CONVERSATION"
        }
        val execution = HistoryRequestExecution(
            type = HistoryRequestType.CONVERSATION,
            routedHistoryIds = routedIds,
            matchedHistoryIds = routedIds,
            debug = "type=CONVERSATION bypass=TEMPORAL_SQL_EMBEDDING " +
                "reason=$bypassReason original_type=${extractedRequestType ?: HistoryRequestType.CONVERSATION} " +
                "active=${routedIds.size}"
        )
        SearchDebugLogger.d(execution.debug)
        updateState { state ->
            state.copy(
                memoryInspector = state.memoryInspector.copy(
                    lastQueryText = trimmed,
                    lastQueryPrompt = extractedSearchQuery.prompt,
                    lastQueryRawResult = extractedSearchQuery.rawResult,
                    lastExtractedSearchQuery = extractedSearchQuery.query,
                    lastQueryStatus = execution.debug,
                    retrievedHistoryIds = routedIds,
                    lastTemporalEvidence = "-",
                    lastTemporalLexical = "-",
                    lastTemporalConditions = "-",
                    lastTemporalClassifications = "-",
                    lastTemporalSemanticEvidence = "-",
                    lastTemporalResolved = "-",
                    lastTemporalPrompt = "",
                    lastTemporalRawResult = "",
                    lastTemporalSqlApplied = false,
                    lastTemporalSqlCandidateCount = null,
                    lastTemporalSqlQuery = "-",
                    lastTemporalSqlResultIds = emptyList(),
                    lastTemporalCandidateSource = "CONVERSATION_BYPASS",
                    lastSqlMatched = false,
                    lastFieldSqlMatches = emptyList(),
                    lastRequestExecution = execution.debug,
                    lastRequestMatchedIds = routedIds,
                    lastHybridCandidates = emptyList(),
                    lastSemanticResults = emptyList(),
                    lastEmbeddingSearchAttempted = false
                )
            )
        }
        return ChatRetrieval(
            records = allRecords,
            historyIds = routedIds,
            evidence = null,
            conversationLinkedHistoryId = linkedHistoryId,
            requestExecution = execution,
            extractedQuery = extractedSearchQuery?.query
        )
    }

    // 하이브리드 경로는 QExtractor 결과를 Temporal Resolver에 전달한다.
    performance.phase(performance.active("chat"), "시간 조건 해석")
    val temporalEvidence = if (hybridMode) {
        val validated = extractedSearchQuery?.query?.let {
            QueryExtractor.validatedTemporalEvidence(it, temporalSourceText)
        } ?: TemporalEvidence()
        deterministicTemporalEvidence.merge(validated)
    } else legacyTemporalEvidence
    val temporalInterpretation = if (hybridMode && temporalEvidence != null) {
        cancellableResult {
            queryInterpretationCoordinator.interpretTemporal(temporalEvidence)
        }.onFailure { error ->
            updateState { it.copy(notice = "Temporal 해석을 건너뜁니다: ${error.message ?: "오류"}") }
        }.getOrElse {
            // ML 해석이 실패해도 deterministic 날짜/lexical 결과는 보존한다.
            TemporalInterpretation(
                conditions = emptyList(),
                lexical = com.example.chatagent.feature.chat.retrieval.temporal.DayPartLexicalResolver
                    .preprocess(temporalEvidence)
            )
        }
    } else TemporalInterpretation()
    val resolvedTemporal = if (hybridMode) {
        TemporalQueryResolver.resolve(
            temporalInterpretation.conditions,
            lexical = temporalInterpretation.lexical
        )
    } else com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery()
    val temporalSqlApplied = hybridMode && (
        resolvedTemporal.hardStartTimestamp != null ||
            resolvedTemporal.hourRange != null ||
            resolvedTemporal.clockStartMinuteOfDay != null ||
            resolvedTemporal.recurringWeekdays.isNotEmpty() ||
            resolvedTemporal.daysOfMonth.isNotEmpty()
        )
    // null은 "Temporal SQL 미적용", emptyList는 "SQL 적용 결과 0건"이다.
    // 이 둘을 끝까지 구분해야 빈 SQL 결과가 전체 History fallback으로 바뀌지 않는다.
    performance.phase(performance.active("chat"), "시간 SQL 필터")
    val temporalSqlCandidateIds = if (temporalSqlApplied) {
        cancellableResult { historyRepository.searchTimestampCandidateIds(resolvedTemporal) }
            .onFailure { error ->
                updateState { it.copy(notice = "시간 후보 검색에 실패했습니다: ${error.message ?: "오류"}") }
            }
            .getOrDefault(emptyList())
    } else null
    if (hybridMode) {
        val temporalSqlCandidateCount = temporalSqlCandidateIds?.size
        val temporalCandidateSource = when {
            !temporalSqlApplied -> "ALL_HISTORY_EMBEDDING"
            temporalSqlCandidateIds.isNullOrEmpty() -> "ROOM_TIMESTAMP_SQL_EMPTY"
            else -> "ROOM_TIMESTAMP_SQL"
        }
        val temporalSqlQuery = if (temporalSqlApplied) {
            SearchDebugLogger.describeTemporal(resolvedTemporal)
        } else "-"
        val conditionDebug = temporalInterpretation.conditions.joinToString("; ") {
            "${it.evidence}(${it.direction},${it.amount},${it.unit},${it.mode},approx=${it.approximate})"
        }.ifBlank { "-" }
        val classificationDebug = temporalInterpretation.classifications.joinToString("\n") {
            "${it.evidence}(is_temporal=${it.isTemporal}, direction=${it.direction}, " +
                "amount=${it.amount}, unit=${it.unit}, mode=${it.mode}, approx=${it.approximate})"
        }.ifBlank { "-" }
        SearchDebugLogger.d("temporal evidence: date=${temporalEvidence?.dateEvidence.orEmpty()}, time=${temporalEvidence?.timeEvidence.orEmpty()}")
        SearchDebugLogger.d("temporal classifications: $classificationDebug")
        SearchDebugLogger.d("temporal conditions: $conditionDebug")
        SearchDebugLogger.d("temporal semantic evidence: ${temporalInterpretation.semanticEvidence}")
        SearchDebugLogger.d("temporal resolved: ${SearchDebugLogger.describeTemporal(resolvedTemporal)}")
        SearchDebugLogger.d("temporal SQL applied=$temporalSqlApplied, candidates=${temporalSqlCandidateIds?.size ?: "not-applied"}")
        updateState { state ->
            state.copy(memoryInspector = state.memoryInspector.copy(
                lastQueryPrompt = listOfNotNull(
                    extractedSearchQuery?.prompt,
                    temporalInterpretation.prompt
                ).joinToString("\n\n--- TEMPORAL ---\n\n"),
                lastQueryRawResult = listOfNotNull(
                    extractedSearchQuery?.rawResult,
                    temporalInterpretation.rawResult
                ).joinToString("\n\n--- TEMPORAL ---\n\n"),
                lastTemporalEvidence = "date=${temporalEvidence?.dateEvidence.orEmpty()} time=${temporalEvidence?.timeEvidence.orEmpty()}",
                lastTemporalPrompt = temporalInterpretation.prompt,
                lastTemporalRawResult = temporalInterpretation.rawResult,
                lastTemporalLexical = temporalInterpretation.lexical.let { lexical ->
                    buildString {
                        lexical.explicitClock?.let { append("clock=${it.hour}:${it.minute}; ") }
                        lexical.dayPart?.let { append("${it.consumedEvidence.joinToString(", ")} -> ${it.dayPart} ${it.hourRange}; ") }
                        append("weekdays=${lexical.recurringWeekdays}; monthDays=${lexical.daysOfMonth}; ")
                        append("dates=${lexical.explicitDates}; recency=${lexical.recencyHint}; ")
                        append("remainingDate=${lexical.remainingDateEvidence}; remainingTime=${lexical.remainingTimeEvidence}")
                    }
                },
                lastTemporalConditions = conditionDebug,
                lastTemporalClassifications = classificationDebug,
                lastTemporalSemanticEvidence = temporalInterpretation.semanticEvidence.joinToString(", ").ifBlank { "-" },
                lastTemporalResolved = SearchDebugLogger.describeTemporal(resolvedTemporal) +
                    ", dateScope=${resolvedTemporal.dateScope ?: "-"}, timeScope=${resolvedTemporal.timeScope ?: "-"}",
                lastTemporalSqlApplied = temporalSqlApplied,
                lastTemporalSqlCandidateCount = temporalSqlCandidateCount,
                lastTemporalSqlQuery = temporalSqlQuery,
                lastTemporalSqlResultIds = temporalSqlCandidateIds.orEmpty(),
                lastTemporalCandidateSource = temporalCandidateSource
            ))
        }
    }
    if (hybridMode) {
        updateState { state ->
            state.copy(memoryInspector = state.memoryInspector.copy(
                lastExtractedSearchQuery = extractedSearchQuery?.query,
                lastQueryPrompt = extractedSearchQuery?.prompt.orEmpty(),
                lastQueryRawResult = extractedSearchQuery?.rawResult.orEmpty()
            ))
        }
    }
    val extractionFailed = hybridMode && extractedSearchQuery?.query == null
    // 구조화 JSON이 잘리거나 파싱에 실패해도 검색 자체를 포기하지 않는다.
    // 빈 구조를 사용해 사용자 원문 전체와 History note embedding을 비교한다.
    val extracted = extractedSearchQuery?.query ?: if (hybridMode) ExtractedSearchQuery() else null
    val hasSemanticFieldCondition = extracted?.conditions.orEmpty().any { condition ->
        condition.field.uppercase() in setOf("NOTE", "ROUTE", "MOOD")
    }
    val hasSearchFieldCondition = extracted?.conditions.orEmpty().any { condition ->
        !condition.field.equals("ACTIVITY", ignoreCase = true)
    }
    val hasTemporalSemanticEvidence =
        temporalInterpretation.classifications.any { !it.isTemporal } ||
            temporalInterpretation.semanticEvidence.isNotEmpty()
    // `최근`만 있으면 최신 5개를 먼저 고르는 것이 맞지만, `최근 + 고양이`처럼
    // 별도의 검색 단서가 있으면 전체 History를 의미 검색한 뒤 recency를 가점으로 쓴다.
    val shouldLimitRecentCandidates = shouldLimitRecentCandidates(
        hybridMode, resolvedTemporal.recencyHint, extractionFailed,
        hasSearchFieldCondition, hasTemporalSemanticEvidence)
    val latestSingleRequested = shouldLimitRecentCandidates &&
        extracted != null &&
        HistoryRequestType.from(extracted.request.type) == HistoryRequestType.RETRIEVE &&
        (
            resolvedTemporal.recencyHint == com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint.VERY_RECENT ||
                temporalEvidence?.dateEvidence.orEmpty().any(QueryExtractor::isLatestSingleEvidence)
            )
    val temporalScopedRecords = scopeTemporalCandidates(
        allRecords, if (temporalSqlApplied) temporalSqlCandidateIds.orEmpty() else null,
        hybridMode, resolvedTemporal, if (shouldLimitRecentCandidates) (if (latestSingleRequested) 1 else 5) else null)
    val temporalScopedIds = temporalScopedRecords.map { it.id }
    performance.phase(performance.active("chat"), "날씨 조건 정규화")
    val weatherNormalization = if (hybridMode && extracted != null) {
        cancellableResult { normalizeWeatherConditionsForSearch(extracted.conditions) }
            .onFailure { error ->
                updateState { it.copy(notice = "날씨 의미 정규화를 건너뜁니다: ${error.message ?: "오류"}") }
            }
            .getOrNull()
    } else null
    weatherNormalization?.decisions.orEmpty().forEach { decision ->
        SearchDebugLogger.d(
            "weather normalize evidence=${decision.evidence} canonical=${decision.canonical ?: "REJECTED"} " +
                "top=${decision.topScore?.let { String.format(Locale.US, "%.3f", it) } ?: "-"} " +
                "margin=${decision.margin?.let { String.format(Locale.US, "%.3f", it) } ?: "-"} " +
                "scores=${decision.scores.entries.joinToString { (label, score) ->
                    "$label:${String.format(Locale.US, "%.3f", score)}"
                }}"
        )
    }
    val weatherNormalizedExtracted = extracted?.copy(
        conditions = weatherNormalization?.conditions ?: extracted.conditions
    )
    performance.phase(performance.active("chat"), "필드 SQL 필터")
    val rawSqlConditionMatches = if (hybridMode && weatherNormalizedExtracted != null && temporalScopedIds.isNotEmpty()) {
        cancellableResult {
            historyRepository.searchFieldConditionMatches(temporalScopedIds, weatherNormalizedExtracted.conditions)
        }.onFailure { error ->
            updateState { it.copy(notice = "필드 SQL 검색을 건너뜁니다: ${error.message ?: "오류"}") }
        }.getOrDefault(emptyMap())
    } else emptyMap()
    val normalizedConditions = SearchConditionNormalizer.normalize(
        conditions = weatherNormalizedExtracted?.conditions.orEmpty(),
        sqlMatches = rawSqlConditionMatches
    )
    val effectiveExtracted = weatherNormalizedExtracted?.copy(conditions = normalizedConditions.conditions)
    val mediaSemanticFallbackNeeded = effectiveExtracted?.conditions.orEmpty().any { condition ->
        condition.field.equals("MEDIA", ignoreCase = true) && rawSqlConditionMatches[condition].orEmpty().isEmpty()
    }
    val locationScope = LocationConditionScope.resolve(
        candidateIds = temporalScopedIds,
        conditions = effectiveExtracted?.conditions.orEmpty(),
        sqlMatches = rawSqlConditionMatches,
        semanticSearchRequested = hasSemanticFieldCondition || hasTemporalSemanticEvidence || mediaSemanticFallbackNeeded
    )
    val scopedRecords = temporalScopedRecords.filter { it.id in locationScope.historyIds }
    val scopedIds = scopedRecords.map { it.id }
    val sqlConditionMatches = rawSqlConditionMatches.mapValues { (_, ids) -> ids.intersect(locationScope.historyIds) }
    if (locationScope.applied) {
        SearchDebugLogger.d(
            "location SQL policy=ADDRESS_OR_WALK_ALIAS base=${temporalScopedIds.size} " +
                "matched=${scopedIds.size} sql_only=${locationScope.sqlOnly} ids=${scopedIds.joinToString()}"
        )
    }
    if (normalizedConditions.removed.isNotEmpty()) {
        SearchDebugLogger.d(
            "effective conditions removed=" + normalizedConditions.removed.joinToString { condition ->
                "${condition.field}:${condition.evidence.ifBlank { condition.value }}"
            }
        )
    }
    SearchDebugLogger.d(
        "effective conditions=" + normalizedConditions.conditions.joinToString { condition ->
            "${condition.field}:${condition.evidence.ifBlank { condition.value }}"
        }
    )
    performance.phase(performance.active("chat"), "출력 대상 확인")
    val exactOutputHistoryIds = if (hybridMode && uiState.value.historyEnabled && effectiveExtracted != null) {
        com.example.chatagent.feature.chat.retrieval.HistoryOutputLookup.exactIds(
            request = effectiveExtracted.request,
            records = scopedRecords,
            conditions = effectiveExtracted.conditions,
            sqlConditionMatches = sqlConditionMatches,
            temporalScopeApplied = temporalSqlApplied,
            recencyRequested = resolvedTemporal.recencyHint != com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint.NONE
        )
    } else null
    val requestType = effectiveExtracted?.request?.let { HistoryRequestType.from(it.type) } ?: HistoryRequestType.RETRIEVE
    val unstructuredOutputLookup = hybridMode && effectiveExtracted != null &&
        requestType in setOf(HistoryRequestType.RETRIEVE, HistoryRequestType.CONVERSATION) &&
        effectiveExtracted.conditions.isEmpty() &&
        effectiveExtracted.request.outputs.isNotEmpty() &&
        !temporalSqlApplied &&
        resolvedTemporal.recencyHint == com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint.NONE &&
        conversationContext.activeHistoryIds.isEmpty()
    performance.phase(performance.active("chat"), "후보 점수 / 임베딩 fallback")
    val semanticSearchRequested = hybridMode && (
        extractionFailed ||
            unstructuredOutputLookup ||
            hasSemanticFieldCondition ||
            hasTemporalSemanticEvidence
        )
    val recencyOnlyRequest = shouldLimitRecentCandidates && effectiveExtracted != null &&
        effectiveExtracted.conditions.all { it.field.equals("ACTIVITY", ignoreCase = true) }
    val candidateScoringNeeded = requestType == HistoryRequestType.RETRIEVE ||
        effectiveExtracted?.conditions?.isNotEmpty() == true || semanticSearchRequested
    SearchDebugLogger.d("field SQL candidates=${temporalScopedIds.size}, conditions=${extracted?.conditions?.size ?: 0}")
    if (resolvedTemporal.recencyHint != com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint.NONE) {
        SearchDebugLogger.d(
            "recent candidate policy=${if (shouldLimitRecentCandidates) "LATEST_5" else "ALL_FOR_SEMANTIC"}, " +
                "latestSingle=$latestSingleRequested, " +
                "semanticFields=$hasSemanticFieldCondition searchFields=$hasSearchFieldCondition " +
                "temporalSemantic=$hasTemporalSemanticEvidence"
        )
    }
    rawSqlConditionMatches.forEach { (condition, ids) ->
        val canonical = condition.value.takeIf { it != condition.evidence }?.let { " canonical=$it" }.orEmpty()
        SearchDebugLogger.d("field SQL ${condition.field}:${condition.evidence}$canonical -> ${ids.size} ${ids.joinToString()} " +
            "after_location_scope=${sqlConditionMatches[condition].orEmpty().size}")
    }

    // aggregate/exists/summarize는 Top-K 이전의 전체 점수가 필요하므로 scoped candidate
    // 전체를 채점한다. retrieve/conversation만 RequestExecutor에서 최종 3개로 자른다.
    val canonicalWeatherConditionsOnly = effectiveExtracted?.conditions?.any {
        it.field.equals("WEATHER", ignoreCase = true) &&
            com.example.chatagent.feature.chat.retrieval.condition.WeatherSemanticNormalizer.canonicalValue(it.value) != null
    } == true && effectiveExtracted.conditions.all {
        com.example.chatagent.feature.chat.retrieval.condition.HistoryConditionMatcher.policyFor(it.field) ==
            com.example.chatagent.feature.chat.retrieval.condition.HistoryConditionMatchPolicy.SQL_ONLY
    } && !hasTemporalSemanticEvidence
    val weatherCanonicalSqlOnly = canonicalWeatherConditionsOnly &&
        shouldSkipWeatherEmbeddingForSqlIntersection(
            requestType, scopedRecords, effectiveExtracted?.conditions.orEmpty(), sqlConditionMatches
        )
    val shouldRunHybridEmbedding = hybridMode && effectiveExtracted != null && candidateScoringNeeded &&
        uiState.value.embeddingFallbackEnabled && scopedRecords.isNotEmpty() &&
        exactOutputHistoryIds == null && !recencyOnlyRequest && !locationScope.sqlOnly && !weatherCanonicalSqlOnly
    val embeddingRankedCandidates = if (exactOutputHistoryIds != null) {
        SearchDebugLogger.d("candidate scoring mode=EXACT_OUTPUT_SQL_SKIPPED ids=${exactOutputHistoryIds.size}")
        emptyList()
    } else if (recencyOnlyRequest) {
        SearchDebugLogger.d("candidate scoring mode=RECENCY_ONLY_TIMESTAMP_DESC")
        buildRecencyOrderedCandidates(scopedRecords, effectiveExtracted?.conditions.orEmpty(), sqlConditionMatches)
    } else if (locationScope.sqlOnly) {
        SearchDebugLogger.d("candidate scoring mode=LOCATION_SQL_ONLY embedding_skipped=true")
        emptyList()
    } else if (weatherCanonicalSqlOnly) {
        SearchDebugLogger.d("candidate scoring mode=WEATHER_CANONICAL_SQL_ONLY embedding_skipped=true")
        emptyList()
    } else if (shouldRunHybridEmbedding) {
        cancellableResult {
            searchHybridCandidates(
                query = trimmed,
                extracted = effectiveExtracted,
                temporalInterpretation = temporalInterpretation,
                temporalSqlApplied = temporalSqlApplied,
                temporalSqlCandidateIds = scopedIds,
                sqlConditionMatches = sqlConditionMatches,
                semanticSearchRequested = semanticSearchRequested,
                topK = scopedRecords.size
            )
        }.onFailure { error ->
            updateState { it.copy(notice = "하이브리드 검색을 건너뜁니다: ${error.message ?: "오류"}") }
        }.getOrDefault(emptyList())
    } else emptyList()
    val sqlFallbackCandidates = if (exactOutputHistoryIds == null && hybridMode && effectiveExtracted != null) {
        buildSqlFallbackCandidates(scopedRecords, effectiveExtracted.conditions, sqlConditionMatches)
    } else emptyList()
    val hybridCandidates = (embeddingRankedCandidates + sqlFallbackCandidates)
        .distinctBy(ScoredHistoryCandidate::historyId)
        .sortedByDescending(ScoredHistoryCandidate::combinedScore)
    val baseRequestExecution = if (exactOutputHistoryIds != null) {
        HistoryRequestExecution(
            type = HistoryRequestType.RETRIEVE,
            routedHistoryIds = exactOutputHistoryIds,
            matchedHistoryIds = exactOutputHistoryIds,
            debug = "type=RETRIEVE exact_output_sql=true matched=${exactOutputHistoryIds.size} " +
                "policy=${when (exactOutputHistoryIds.size) {
                    0 -> "NO_MATCH"
                    1 -> "DIRECT_FIELD_ANSWER"
                    in 2..4 -> "FIELD_ANSWER_THEN_CARD"
                    else -> "CARD_BEFORE_ANSWER"
                }}"
        )
    } else if (hybridMode && effectiveExtracted != null) {
        HistoryRequestExecutor.execute(
            request = effectiveExtracted.request,
            scopedRecords = scopedRecords,
            rankedCandidates = hybridCandidates,
            conditions = effectiveExtracted.conditions,
            semanticSearchRequested = semanticSearchRequested,
            temporalScopeApplied = temporalSqlApplied || resolvedTemporal.recencyHint != com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint.NONE,
            activeHistoryIds = conversationContext.activeHistoryIds,
            messages = dependencies.characterMessages()
        )
    } else HistoryRequestExecution(HistoryRequestType.RETRIEVE)
    val directExtractorResponse = extractedSearchQuery?.directConversationResponse
        ?.takeIf {
            baseRequestExecution.type == HistoryRequestType.CONVERSATION &&
                extracted?.conditions.isNullOrEmpty() &&
                temporalEvidence?.dateEvidence.isNullOrEmpty() &&
                temporalEvidence?.timeEvidence.isNullOrEmpty() &&
                conversationContext.activeHistoryIds.isEmpty()
        }
    val requestExecution = if (directExtractorResponse != null) {
        baseRequestExecution.copy(
            directAnswer = directExtractorResponse,
            debug = baseRequestExecution.debug + " direct=QEXTRACTOR_PLAIN_RESPONSE"
        )
    } else baseRequestExecution
    val hybridHasUsefulResult = hybridCandidates.isNotEmpty()

    val semanticResults = if (!hybridMode && uiState.value.embeddingFallbackEnabled) {
        cancellableResult { searchHistorySemanticallyForConversation(trimmed, selectedSearchMode, temporalEvidence) }
            .onFailure { error ->
                updateState { it.copy(notice = "의미 검색을 건너뜁니다: ${error.message ?: "오류"}") }
            }
            .getOrDefault(emptyList())
    } else {
        emptyList()
    }
    val semanticRetrievedIds = if (hybridMode) {
        requestExecution.routedHistoryIds
    } else semanticResults
            .asSequence()
            .filter { it.fusedScore >= ChatSession.SEMANTIC_ROUTING_MIN_SCORE }
            .map { it.semantic.historyId }
            .distinct()
            .take(ChatSession.SEMANTIC_ROUTING_TOP_K)
            .toList()
    val retrievedIds = exactOutputHistoryIds ?: semanticRetrievedIds.take(3)
    val embeddingSearchAttempted = if (hybridMode) shouldRunHybridEmbedding else uiState.value.embeddingFallbackEnabled
    updateState { state ->
        state.copy(
            memoryInspector = state.memoryInspector.copy(
                lastQueryText = trimmed,
                lastQueryStatus = when {
                    hybridMode -> requestExecution.debug
                    semanticRetrievedIds.isNotEmpty() -> "semantic embedding fallback"
                    else -> "embedding / no match"
                },
                lastSqlMatched = if (hybridMode) {
                    (uiState.value.memoryInspector.lastTemporalSqlCandidateCount?.let { it > 0 } == true) ||
                        sqlConditionMatches.values.any(Set<String>::isNotEmpty)
                } else false,
                lastTemporalSqlApplied = if (hybridMode) state.memoryInspector.lastTemporalSqlApplied else null,
                lastTemporalSqlCandidateCount = if (hybridMode) state.memoryInspector.lastTemporalSqlCandidateCount else null,
                retrievedHistoryIds = retrievedIds,
                lastFieldSqlMatches = rawSqlConditionMatches.map { (condition, ids) ->
                    "${condition.field}:${condition.evidence.ifBlank { condition.value }}" +
                        condition.value.takeIf { it != condition.evidence }?.let { " canonical=$it" }.orEmpty() +
                        " -> ${ids.size} [${ids.joinToString()}] " +
                        "after_location_scope=${sqlConditionMatches[condition].orEmpty().size}"
                },
                lastRequestExecution = listOfNotNull(
                    requestExecution.debug,
                    weatherNormalization?.decisions?.takeIf { it.isNotEmpty() }?.joinToString(
                        prefix = "weather_normalization=[",
                        postfix = "]"
                    ) { decision ->
                        "${decision.evidence}->${decision.canonical ?: "REJECTED"}" +
                            "(score=${decision.topScore?.let { String.format(Locale.US, "%.3f", it) } ?: "-"}," +
                            "margin=${decision.margin?.let { String.format(Locale.US, "%.3f", it) } ?: "-"})"
                    },
                    if (locationScope.applied) "location=ADDRESS_OR_WALK_ALIAS " +
                        "base=${temporalScopedIds.size} matched=${scopedIds.size} sql_only=${locationScope.sqlOnly}" else null,
                    requestExecution.directAnswer?.let { "result=$it" },
                    requestExecution.promptContext?.let { "summary_context_chars=${it.length}" }
                ).joinToString("; "),
                lastRequestMatchedIds = requestExecution.matchedHistoryIds,
                lastHybridCandidates = if (hybridMode) hybridCandidates else emptyList(),
                lastEmbeddingSearchAttempted = embeddingSearchAttempted,
                lastSemanticResults = if (hybridMode && hybridHasUsefulResult) hybridCandidates.map { candidate ->
                    HybridHistorySearchResult(
                        semantic = com.example.chatagent.feature.chat.retrieval.embedding.HistorySemanticSearchResult(
                            candidate.historyId,
                            candidate.combinedScore,
                            candidate.wholeScore ?: 0f,
                            candidate.fieldScores["LOCATION"],
                            candidate.fieldScores["NOTE"],
                            candidate.fieldScores["WEATHER"],
                            candidate.fieldScores["MEDIA"]
                        ),
                        temporalScore = candidate.temporalScore,
                        fusedScore = candidate.combinedScore
                    )
                } else semanticResults
            )
        )
    }
    val hybridEvidenceText = if (hybridMode) {
        buildString {
            append("request_type=${requestExecution.type}\n")
            if (requestExecution.type in setOf(HistoryRequestType.RETRIEVE, HistoryRequestType.CONVERSATION)) {
                append("candidate_history_count=${requestExecution.routedHistoryIds.size}\n")
                append("strict_match_count=${requestExecution.matchedHistoryIds.size}\n")
            } else {
                append("matched_history_count=${requestExecution.matchedHistoryIds.size}\n")
            }
            extractedSearchQuery?.query?.conditions?.forEach { condition ->
                append("condition=${condition.field}:${condition.value}, evidence=${condition.evidence}\n")
            }
            temporalInterpretation.semanticEvidence.takeIf { it.isNotEmpty() }?.let { evidence ->
                append("semantic_evidence=${evidence.joinToString(", ")}\n")
            }
            requestExecution.promptContext?.let { append(it).append('\n') }
            // retrieve/conversation만 카드/active에 쓰는 상위 결과를 근거로 보낸다.
            hybridCandidates.filter { it.historyId in requestExecution.routedHistoryIds }.forEach { candidate ->
                append(
                    "history_id=${candidate.historyId}, timestamp=${candidate.timestamp}, " +
                        "score=${"%.3f".format(Locale.US, candidate.combinedScore)}, " +
                        "matched=${candidate.matchedEvidence.joinToString(", ")}, " +
                        "fields=${candidate.matchedFields.joinToString(", ")}\n"
                )
            }
        }.trim().takeIf { it.isNotBlank() }
    } else null

    return ChatRetrieval(
        records = allRecords,
        historyIds = retrievedIds,
        evidence = hybridEvidenceText,
        requestedOutputs = extracted?.request?.outputs.orEmpty(),
        exactOutputHistoryIds = exactOutputHistoryIds,
        hardTemporalConstraintApplied = temporalSqlApplied,
        hardLocationConstraintApplied = locationScope.applied,
        requestExecution = requestExecution,
        extractedQuery = extracted
    )
}
