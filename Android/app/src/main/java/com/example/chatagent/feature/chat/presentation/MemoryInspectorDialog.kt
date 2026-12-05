package com.example.chatagent.feature.chat.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.EpisodeSummarySnapshot
import com.example.chatagent.feature.memory.domain.PendingExtractionSnapshot
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun MemoryInspectorDialog(viewModel: ChatViewModel, onDismiss: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val memoryViewModel: com.example.chatagent.feature.memory.presentation.MemoryManagementViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        factory = com.example.chatagent.feature.memory.presentation.MemoryManagementViewModel.factory(viewModel.memoryRuntime))
    LaunchedEffect(viewModel) {
        while (true) {
            memoryViewModel.refresh()
            delay(1_000)
        }
    }
    MemoryInspectorDialog(
        state = state.memoryInspector,
        histories = state.historyRecords,
        searchMode = state.historySearchMode,
        onSearchModeSelected = viewModel::setHistorySearchMode,
        embeddingFallbackEnabled = state.embeddingFallbackEnabled,
        onEmbeddingFallbackChanged = viewModel::setEmbeddingFallbackEnabled,
        onRefresh = memoryViewModel::refresh,
        onProcessNext = memoryViewModel::processNext,
        onEmbeddingRebuild = viewModel::rebuildAllHistoryEmbeddings,
        onEmbeddingSearch = viewModel::runSemanticHistorySearch,
        onClearExtractedMemory = memoryViewModel::deleteExtractedMemory,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemoryInspectorDialog(
    state: MemoryInspectorUiState,
    histories: List<HistoryItem>,
    searchMode: HistorySearchMode,
    onSearchModeSelected: (HistorySearchMode) -> Unit,
    embeddingFallbackEnabled: Boolean,
    onEmbeddingFallbackChanged: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onProcessNext: () -> Unit,
    onEmbeddingRebuild: () -> Unit,
    onEmbeddingSearch: () -> Unit,
    onClearExtractedMemory: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showClearMemoryDialog by remember { mutableStateOf(false) }
    var searchEmbeddingExpanded by remember { mutableStateOf(false) }
    val tabs = listOf("Perf", "Query", "Context", "Queue", "Memories", "Legacy")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Memory Inspector") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        TextButton(
                            onClick = { searchEmbeddingExpanded = !searchEmbeddingExpanded },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                Text("검색/임베딩 설정", fontWeight = FontWeight.SemiBold)
                                Text(
                                    searchModeLabel(searchMode),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(if (searchEmbeddingExpanded) "접기" else "펼치기")
                        }
                        if (searchEmbeddingExpanded) {
                            HorizontalDivider()
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text("History 검색 모드", style = MaterialTheme.typography.labelLarge)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID,
                                        HistorySearchMode.TOOL_AGENT,
                                        HistorySearchMode.TOOL_AGENT_LOOP,
                                        HistorySearchMode.CONTEXT_AGENT
                                    ).forEach { mode ->
                                        FilterChip(
                                            selected = searchMode == mode,
                                            onClick = { onSearchModeSelected(mode) },
                                            label = { Text(searchModeLabel(mode)) }
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Embedding fallback", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Switch(
                                        checked = embeddingFallbackEnabled,
                                        onCheckedChange = onEmbeddingFallbackChanged
                                    )
                                }
                                Text("Embedding 작업", style = MaterialTheme.typography.labelLarge)
                                Text("필요한 기록의 임베딩은 검색할 때 자동 생성됩니다.", style = MaterialTheme.typography.bodySmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    TextButton(onClick = onEmbeddingRebuild, enabled = !state.embeddingBusy && !state.isLoading) { Text(if (state.embeddingIndexing) "생성 중" else "전체 재생성") }
                                    TextButton(onClick = onEmbeddingSearch, enabled = !state.embeddingBusy && !state.isLoading && state.lastQueryText.isNotBlank()) { Text("검색") }
                                }
                                if (state.embeddingModelName.isNotBlank() || state.embeddingError != null || state.embeddingIndexedCount > 0) {
                                    MemoryInfoBlock(
                                        title = "Embedding Runtime",
                                        lines = listOf(
                                            "model=${state.embeddingModelName.ifBlank { "-" }}",
                                            "load=${state.embeddingLoadMs?.let { "${it}ms" } ?: "-"}",
                                            "embed=${state.embeddingMs?.let { "${it}ms" } ?: "-"}",
                                            "unload=${state.embeddingUnloadMs?.let { "${it}ms" } ?: "-"}",
                                            "dimension=${state.embeddingDimension ?: "-"}",
                                            "indexed=${state.embeddingIndexedCount}",
                                            "semantic=${state.lastSemanticResults.joinToString { "${it.semantic.historyId}:${"%.3f".format(it.fusedScore)}" }.ifBlank { "-" }}",
                                            "error=${state.embeddingError ?: "-"}"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
                Text("처리 상태", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                ) {
                    MemoryStatChip("pending", state.pendingCount)
                    MemoryStatChip("processing", state.processingCount)
                    MemoryStatChip("done", state.doneCount)
                    MemoryStatChip("failed", state.failedCount)
                    MemoryStatChip("memories", state.claims.size)
                    MemoryStatChip("legacy summary", state.summaries.size)
                }
                if (state.lastProcessResult != null) {
                    Text(
                        text = state.lastProcessResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                if (state.processorStatus !is MemoryProcessorStatus.Idle) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = memoryProcessorLabel(state.processorStatus),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
                    )
                }
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, maxLines = 1) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (selectedTab) {
                    0 -> PipelinePerformanceTab()
                    1 -> MemoryQueryTab(state, histories, embeddingFallbackEnabled)
                    2 -> MemoryContextTab(state, histories)
                    3 -> MemoryQueueTab(state.pending)
                    4 -> MemoryClaimsTab(state.claims)
                    5 -> MemorySummaryTab(state.summaries)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh, enabled = !state.isLoading) {
                Text(if (state.isLoading) "읽는 중" else "새로고침")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onProcessNext, enabled = !state.isLoading) {
                    Text("최대 5건 처리")
                }
                TextButton(
                    onClick = { showClearMemoryDialog = true },
                    enabled = !state.isLoading && (state.claims.isNotEmpty() || state.summaries.isNotEmpty() ||
                        state.queueStats.pending > 0 || state.queueStats.processing > 0 ||
                        state.queueStats.done > 0 || state.queueStats.failed > 0)
                ) {
                    Text("Memories 비우기", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) {
                    Text("닫기")
                }
            }
        }
    )
    if (showClearMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearMemoryDialog = false },
            title = { Text("추출된 메모리를 비울까요?") },
            text = { Text("저장된 memories, episode summary, 대기·실패를 포함한 메모리 작업을 모두 삭제합니다. 대화 로그와 History 원본은 유지됩니다.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearMemoryDialog = false
                        onClearExtractedMemory()
                    }
                ) {
                    Text("비우기", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoryDialog = false }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun MemoryQueryTab(
    state: MemoryInspectorUiState,
    histories: List<HistoryItem>,
    embeddingFallbackEnabled: Boolean
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val query = state.lastExtractedSearchQuery
        if (query?.request?.type == "recommend" || state.lastQueryTrace.any { it.stage.startsWith("추천") }) {
            item {
                MemoryInfoBlock(
                    title = "추천 / 추천 반응 추출",
                    initiallyExpanded = true,
                    lines = buildList {
                        add("사용자 발화: ${state.lastQueryText}")
                        add("최종 유형: ${query?.request?.type ?: "해석 실패"}")
                        if (query?.request?.type == "recommend") {
                            add("분야: ${query.recommend.domains.joinToString().ifBlank { "직전 추천 참조" }}")
                            add("행동: ${query.recommend.action}")
                            add("감정: ${query.recommend.sentiment}")
                            add("추출 근거(보정 후): ${query.recommend.evidence.ifBlank { "없음" }}")
                        }
                        add("아래 호출 기록에서 보정 전 모델 원문과 전달한 추천 문맥을 확인할 수 있습니다.")
                    }
                )
            }
        }
        state.lastQueryTrace.forEachIndexed { index, trace ->
            item {
                MemoryInfoBlock(
                    title = "요청 해석 호출 ${index + 1} · ${trace.stage}",
                    lines = listOf(
                        "JSON 파싱: ${if (trace.parsed) "성공" else "실패"}",
                        "모델 원문 (${trace.rawResult.length}자):",
                        trace.rawResult.ifBlank { "(빈 출력)" }
                    )
                )
            }
            item {
                MemoryInfoBlock(
                    title = "호출 ${index + 1} 프롬프트 · 입력 문맥 포함",
                    lines = trace.prompt.lines()
                )
            }
        }
        item {
            MemoryInfoBlock(
                title = "검색 추출 / 후보 검색",
                lines = listOf(
                    "status=${state.lastQueryStatus}",
                    "input=${state.lastQueryText.ifBlank { "-" }}",
                    "temporal_evidence=${state.lastTemporalEvidence.ifBlank { "-" }}",
                    "temporal_lexical=${state.lastTemporalLexical.ifBlank { "-" }}",
                    "temporal_conditions=${state.lastTemporalConditions.ifBlank { "-" }}",
                    "temporal_classifications=${state.lastTemporalClassifications.ifBlank { "-" }}",
                    "semantic_evidence=${state.lastTemporalSemanticEvidence.ifBlank { "-" }}",
                    "temporal_resolved=${state.lastTemporalResolved.ifBlank { "-" }}",
                    "temporal_sql_applied=${state.lastTemporalSqlApplied?.let { if (it) "YES" else "NO" } ?: "-"}",
                    "temporal_sql_candidates=${state.lastTemporalSqlCandidateCount ?: "-"}",
                    "temporal_candidate_source=${state.lastTemporalCandidateSource.ifBlank { "-" }}",
                    "room_sql_result=${state.lastSqlMatched?.let { if (it) "YES" else "NO" } ?: "-"}",
                    "request_execution=${state.lastRequestExecution.ifBlank { "-" }}",
                    "request_matched=${state.lastRequestMatchedIds.size}",
                    "embedding_fallback=${when {
                        !embeddingFallbackEnabled -> "DISABLED"
                        state.lastRequestExecution.contains("exact_output_sql=true") -> "SKIPPED_EXACT_SQL"
                        !state.lastEmbeddingSearchAttempted -> "SKIPPED"
                        state.lastSemanticResults.isNotEmpty() -> "USED_WITH_RESULTS"
                        else -> "ATTEMPTED_EMPTY"
                    }}"
                )
            )
        }
        item {
            val query = state.lastExtractedSearchQuery
            MemoryInfoBlock(
                title = "요청 분류 및 조건 추출 결과",
                lines = if (query == null) {
                    listOf(
                        "parse=${if (state.lastQueryPrompt.isBlank() && state.lastQueryTrace.isEmpty()) "NOT_RUN" else "FAILED"}",
                        "prompt_chars=${state.lastQueryPrompt.length}",
                        "raw_chars=${state.lastQueryRawResult.length}"
                    )
                } else {
                    buildList {
                        add("parse=SUCCESS")
                        add("prompt_chars=${state.lastQueryPrompt.length}, raw_chars=${state.lastQueryRawResult.length}")
                        add("request.type=${query.request.type}")
                        add("request.evidence=${query.request.evidence.ifBlank { "-" }}")
                        add("request.outputs=${query.request.outputs.joinToString(", ").ifBlank { "-" }}")
                        add("recommend.domains=${query.recommend.domains.joinToString(", ").ifBlank { "-" }}")
                        add("recommend.action=${query.recommend.action}")
                        add("recommend.sentiment=${query.recommend.sentiment}")
                        add("recommend.evidence=${query.recommend.evidence.ifBlank { "-" }}")
                        if (query.request.aggregations.isEmpty()) {
                            add("request.aggregations=-")
                        } else {
                            query.request.aggregations.forEach { aggregation ->
                                add(
                                    "aggregation=${aggregation.operator}:${aggregation.field}, " +
                                        "limit=${aggregation.limit ?: "-"}"
                                )
                            }
                        }
                        query.target?.let { add("target=${it.field}: ${it.evidence.ifBlank { "-" }}") }
                        if (query.target != null || query.intent != null) {
                            add("legacy.intent=${query.intent ?: "-"}")
                        }
                        add("date=${query.dateEvidence.joinToString(", ").ifBlank { "-" }}, scope=${query.dateScope ?: "-"}")
                        add("time=${query.timeEvidence.joinToString(", ").ifBlank { "-" }}, scope=${query.timeScope ?: "-"}")
                        if (query.conditions.isEmpty()) {
                            add("conditions=-")
                        } else {
                            query.conditions.forEach { condition ->
                                add("condition=${condition.field}: value=${condition.value}, evidence=${condition.evidence}")
                            }
                        }
                    }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "1. QExtractor LLM Raw Result",
                lines = state.lastQueryRawResult.ifBlank { "-" }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "1. QExtractor Prompt",
                lines = state.lastQueryPrompt.ifBlank { "-" }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "2. Time Range Matching",
                lines = listOf(
                    "input=${state.lastTemporalEvidence.ifBlank { "-" }}",
                    "lexical=${state.lastTemporalLexical.ifBlank { "-" }}",
                    "classifications=${state.lastTemporalClassifications.ifBlank { "-" }}",
                    "semantic_evidence=${state.lastTemporalSemanticEvidence.ifBlank { "-" }}",
                    "resolved=${state.lastTemporalResolved.ifBlank { "-" }}",
                    "sql_applied=${state.lastTemporalSqlApplied?.let { if (it) "YES" else "NO" } ?: "-"}",
                    "candidate_count=${state.lastTemporalSqlCandidateCount ?: "-"}",
                    "candidate_source=${state.lastTemporalCandidateSource.ifBlank { "-" }}"
                )
            )
        }
        item {
            MemoryInfoBlock(
                title = "3. Temporal ML Output JSON",
                lines = state.lastTemporalRawResult.ifBlank { "-" }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "3-1. ML Predictions · 6 Fields",
                lines = state.lastTemporalClassifications.ifBlank { "-" }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "4-2. Field Condition Room SQL",
                lines = state.lastFieldSqlMatches.ifEmpty { listOf("-") }
            )
        }
        item {
            MemoryInfoBlock(
                title = "3-2. Temporal ML Input · Normalization · Timing",
                lines = state.lastTemporalPrompt.ifBlank { "-" }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "4. Executed Temporal Room Query",
                lines = listOf(
                    state.lastTemporalSqlQuery.ifBlank { "-" },
                    "result_ids=${state.lastTemporalSqlResultIds.joinToString(", ").ifBlank { "-" }}"
                )
            )
        }
        item {
            MemoryInfoBlock(
                title = "4-1. Temporal SQL Candidates (actual time)",
                lines = if (state.lastTemporalSqlResultIds.isEmpty()) {
                    listOf("-")
                } else {
                    state.lastTemporalSqlResultIds.mapIndexed { index, id ->
                        val record = histories.firstOrNull { it.id == id }
                        if (record == null) {
                            "#${index + 1} $id · record not loaded"
                        } else {
                            val location = record.locationAddress.ifBlank { "-" }
                            "#${index + 1} ${record.id} · ${formatFullHistoryTime(record.timestamp)} · $location"
                        }
                    }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "5. Candidates → Final Scores",
                lines = if (state.lastHybridCandidates.isEmpty()) {
                    listOf(when {
                        state.lastRequestExecution.contains("exact_output_sql=true") ->
                            "필드 SQL 결과로 확정되어 임베딩 점수를 계산하지 않았습니다."
                        state.lastRequestExecution.contains("CONVERSATION") ->
                            "요청이 conversation으로 분류되어 임베딩 검색을 건너뛰었습니다."
                        state.lastRequestExecution.contains("location=ADDRESS_OR_WALK_ALIAS") &&
                            state.lastRequestExecution.contains("matched=0") ->
                            "LOCATION 주소·별칭 조건에 맞는 기록이 0건이라 임베딩 후보도 없습니다."
                        state.lastTemporalSqlApplied == true && state.lastTemporalSqlCandidateCount == 0 ->
                            "날짜·시간 SQL 후보가 0건이라 임베딩할 기록이 없습니다."
                        !state.lastEmbeddingSearchAttempted ->
                            "임베딩 검색이 실행되지 않았습니다. Request Execution의 skip 사유를 확인하세요."
                        else -> "임베딩 검색은 실행됐지만 점수가 있는 후보가 없습니다. 인덱스와 조건을 확인하세요."
                    })
                } else {
                    state.lastHybridCandidates.mapIndexed { index, candidate ->
                        val fields = candidate.fieldScores.entries.joinToString(", ") {
                            "${it.key}=${"%.3f".format(Locale.US, it.value)}"
                        }.ifBlank { "-" }
                        val conditionScores = candidate.conditionScores.entries.joinToString(", ") {
                            "${it.key}=${"%.3f".format(Locale.US, it.value)}"
                        }.ifBlank { "-" }
                        val mediaConditionScores = candidate.conditionScores.entries
                            .filter { it.key.startsWith("MEDIA:") }
                            .joinToString(", ") { "${it.key}=${"%.3f".format(Locale.US, it.value)}" }
                            .ifBlank { "-" }
                        val boostedConditionScores = candidate.boostedConditionScores.entries
                            .joinToString(", ") { "${it.key}=${"%.3f".format(Locale.US, it.value)}" }
                            .ifBlank { "-" }
                        val mediaEmbeddingStatus = candidate.fieldScores["MEDIA"]?.let {
                            "${"%.3f".format(Locale.US, it)}"
                        } ?: if (candidate.semanticQuery == "-") "SQL_FALLBACK" else "MISSING_INDEX"
                        val record = histories.firstOrNull { it.id == candidate.historyId }
                        val location = record?.locationAddress?.ifBlank { "-" } ?: "-"
                        "#${index + 1} ${candidate.historyId} " +
                            "time=${formatFullHistoryTime(candidate.timestamp)}, location=$location, " +
                            "mode=${if (candidate.semanticNoteMode) "SEMANTIC_NOTE" else "DEFAULT"}, " +
                            "query=${candidate.semanticQuery}, " +
                            "combined=${"%.3f".format(Locale.US, candidate.combinedScore)}, " +
                            "whole=${candidate.wholeScore?.let { "%.3f".format(Locale.US, it) } ?: "-"}, " +
                            "lexical=${"%.3f".format(Locale.US, candidate.lexicalScore)}, " +
                            "fields={$fields}, " +
                            "condition_cs={$conditionScores}, " +
                            "condition_overlap_x2={$boostedConditionScores}, " +
                            "media_embedding=$mediaEmbeddingStatus, media_condition_cs={$mediaConditionScores}, " +
                            "media_name_overlap=${candidate.mediaNameOverlap}, " +
                            "media_rank_score=${candidate.mediaRankingScore?.let { "%.3f".format(Locale.US, it) } ?: "-"}, " +
                            "sql_evidence=${candidate.sqlMatchedEvidence.joinToString(", ").ifBlank { "-" }}, " +
                            "all_conditions=${candidate.matchesAllConditions}, " +
                            "note_core=${candidate.targetScore?.let { "%.3f".format(Locale.US, it) } ?: "-"}, " +
                            "field_bonus=${"%.3f".format(Locale.US, candidate.fieldBonusScore)}, " +
                            "temporal=${"%.3f".format(Locale.US, candidate.temporalScore)}, " +
                            "matched=${candidate.matchedEvidence.joinToString(", ").ifBlank { "-" }}, " +
                            "fields=${candidate.matchedFields.joinToString(", ").ifBlank { "-" }}"
                    }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "6. Request Execution",
                lines = buildList {
                    add(state.lastRequestExecution.ifBlank { "-" })
                    add("full_matched_ids=${state.lastRequestMatchedIds.joinToString(", ").ifBlank { "-" }}")
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "Retrieved / Context Injected",
                lines = if (state.retrievedHistoryIds.isEmpty()) {
                    listOf("-")
                } else {
                    state.retrievedHistoryIds.map { id -> formatHistoryLabel(id, histories) }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "Prompt Context Preview",
                lines = state.lastContextPreview
                    .ifBlank { "-" }
                    .lines()
                    .take(12)
            )
        }
    }
}

@Composable
private fun MemoryContextTab(
    state: MemoryInspectorUiState,
    histories: List<HistoryItem>
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            MemoryInfoBlock(
                title = "L3 검색 후보별 점수",
                initiallyExpanded = true,
                lines = state.lastMemorySearchDebug.ifBlank { "아직 L3 검색 결과가 없습니다." }.lines()
            )
        }
        item {
            MemoryInfoBlock(
                title = "최근 대화에 주입된 프로필",
                initiallyExpanded = true,
                lines = buildList {
                    add("요청: ${state.lastQueryText.ifBlank { "-" }}")
                    add("응답 경로: ${state.lastInjectedProfileSource.ifBlank { "아직 모델 요청 없음" }}")
                    if (state.lastInjectedProfile.isBlank()) {
                        add("주입된 프로필 없음")
                    } else {
                        addAll(state.lastInjectedProfile.lines())
                    }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "Conversation",
                lines = listOf(
                    "id=${state.conversationId.ifBlank { "-" }}",
                    "focus=${state.context.focusStatus.name}"
                )
            )
        }
        item {
            MemoryInfoBlock(
                title = "Active",
                lines = if (state.context.activeHistoryIds.isEmpty()) {
                    listOf("-")
                } else {
                    state.context.activeHistoryIds.map { id -> formatHistoryLabel(id, histories) }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "Candidates",
                lines = if (state.context.candidateHistoryIds.isEmpty()) {
                    listOf("-")
                } else {
                    state.context.candidateHistoryIds.map { id -> formatHistoryLabel(id, histories) }
                }
            )
        }
        item {
            MemoryInfoBlock(
                title = "Topics / Keywords",
                lines = listOf(
                    "keywords=${state.context.recentKeywords.joinToString(", ").ifBlank { "-" }}"
                )
            )
        }
        item {
            MemoryInfoBlock(
                title = "Recent Context Links",
                lines = if (state.contextLinks.isEmpty()) {
                    listOf("-")
                } else {
                    state.contextLinks.take(8).map { link ->
                        "${link.linkType} ${formatConfidence(link.confidence)} -> ${link.historyId ?: "-"}"
                    }
                }
            )
        }
    }
}

@Composable
private fun MemoryQueueTab(items: List<PendingExtractionSnapshot>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isEmpty()) {
            item { EmptyMemoryText("pending extraction 기록이 없습니다.") }
        }
        items(items, key = { it.id }) { pending ->
            MemoryInfoBlock(
                title = "${pending.status} · ${formatInspectorTime(pending.createdAt)}",
                lines = listOf(
                    "message=${pending.sourceMessageId}",
                    "history=${pending.historyId ?: "-"}",
                    "trigger=${pending.triggerReason}, attempts=${pending.attemptCount}",
                    "error=${pending.lastError ?: "-"}"
                )
            )
        }
    }
}

@Composable
private fun MemoryClaimsTab(items: List<AtomicClaimSnapshot>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isEmpty()) {
            item { EmptyMemoryText("저장된 memory가 없습니다.") }
        }
        items(items, key = { it.id }) { claim ->
            MemoryInfoBlock(
                title = "${claim.topic} · ${claim.sentiment ?: "neutral"} · ${claim.profileType}",
                lines = listOf(
                    claim.expression,
                    "reason=${claim.reason}",
                    "historyFields=${claim.historyFields.joinToString().ifBlank { "[]" }}",
                    "message=${claim.sourceMessageId}",
                    "history=${claim.historyId ?: "-"}, media=${claim.mediaId ?: "-"}",
                    "created=${formatInspectorTime(claim.createdAt)}"
                )
            )
        }
    }
}

@Composable
private fun MemorySummaryTab(items: List<EpisodeSummarySnapshot>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isEmpty()) {
            item { EmptyMemoryText("저장된 기존 episode summary가 없습니다.") }
        }
        items(items, key = { it.id }) { summary ->
            MemoryInfoBlock(
                title = "History ${summary.historyId} · ${formatInspectorTime(summary.updatedAt)}",
                lines = listOf(
                    summary.summary,
                    "claims=${summary.sourceClaimIds.ifBlank { "-" }}"
                )
            )
        }
    }
}

@Composable
private fun MemoryInfoBlock(
    title: String,
    lines: List<String>,
    initiallyExpanded: Boolean = false
) {
    var expanded by remember(title) { mutableStateOf(initiallyExpanded) }
    Card(
        shape = AppCardDefaults.InsetShape,
        colors = AppCardDefaults.colors(inset = true),
        border = AppCardDefaults.border(),
        elevation = AppCardDefaults.elevation(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "접기" else "펼치기")
                }
            }
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Column {
                    lines.let { if (expanded) it else it.take(4) }.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) Int.MAX_VALUE else 1,
                            overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryStatChip(label: String, count: Int) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = "$label $count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EmptyMemoryText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(12.dp)
    )
}

private fun formatHistoryLabel(id: String, histories: List<HistoryItem>): String {
    val record = histories.firstOrNull { it.id == id } ?: return id
    val location = record.locationAddress.ifBlank { if (record.isWalkRecord) "산책 기록" else "히스토리 기록" }
    return "$id · ${formatInspectorTime(record.timestamp)} · $location"
}

private fun formatInspectorTime(timestamp: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(timestamp))
}

private fun formatFullHistoryTime(timestamp: Long): String {
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(Date(timestamp))
}

private fun formatConfidence(value: Float): String {
    return String.format(Locale.US, "%.2f", value)
}

private fun searchModeLabel(mode: HistorySearchMode): String = when (mode) {
    HistorySearchMode.CONTEXT_AGENT -> "Context Agent (실험)"
    HistorySearchMode.TOOL_AGENT_LOOP -> "Agent Loop (실험)"
    HistorySearchMode.TOOL_AGENT -> "Tool Agent (실험)"
    HistorySearchMode.QEXTRACTOR_TEMPORAL_HYBRID -> "QExtractor+Temporal"
    else -> mode.name
}
