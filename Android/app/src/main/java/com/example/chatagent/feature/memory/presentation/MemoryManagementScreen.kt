package com.example.chatagent.feature.memory.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.PendingExtractionSnapshot
import com.example.chatagent.feature.memory.domain.ProfileEntrySnapshot
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus
import com.example.chatagent.feature.memory.profile.HistoryFieldProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MemoryManagementScreen(
    extractionModelFile: java.io.File?,
    conversationModelFile: java.io.File?,
    engineBusy: Boolean,
    embeddingBusy: Boolean,
    contextLabel: String,
    lastInjectedProfile: String,
    lastInjectedProfileSource: String,
    memoryViewModel: com.example.chatagent.feature.memory.presentation.MemoryManagementViewModel,
    bottomNavigationPadding: Dp,
    modifier: Modifier = Modifier,
    lastMemorySearchDebug: String = ""
) {
    val memoryState by memoryViewModel.uiState.collectAsState()
    val memory = memoryState.memoryInspector
    val processing = memoryState.isMemoryProcessing || memory.isProfileReclassifying ||
        memory.isTopicReclassifying || memory.isProfileCleaning || memory.processorStatus !is MemoryProcessorStatus.Idle
    val hasAtomicPending = memory.queueStats.pendingAtomicClaims > 0
    val hasSummaryPending = memory.queueStats.pendingSummaries > 0
    val hasTopicPending = memory.queueStats.pendingTopicClassifications > 0
    val hasMissedMedia = memory.queueStats.missedMediaFeedback > 0
    val hasFieldBackfills = memory.queueStats.pendingFieldBackfills > 0
    val requiredModelsReady = (!(hasAtomicPending || memory.queueStats.failedAtomicClaims > 0) ||
        extractionModelFile != null) &&
        (!(hasSummaryPending || hasTopicPending || hasAtomicPending || hasMissedMedia ||
            hasFieldBackfills || memory.failedCount > 0) || conversationModelFile != null)
    val canProcess = (memory.pendingCount > 0 || hasTopicPending || hasMissedMedia ||
        hasFieldBackfills || memory.failedCount > 0) &&
        !processing && !engineBusy && requiredModelsReady

    LaunchedEffect(Unit) {
        memoryViewModel.refresh()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .padding(bottom = bottomNavigationPadding),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("Status", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "대화에서 쌓인 요약과 메모리를 한곳에서 정리하고 처리 상태를 확인할 수 있어요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (contextLabel.isNotBlank()) {
            Text(
                "현재 대화 대상: " + contextLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        MemoryActionCard(
            pendingCount = memory.pendingCount,
            summaryCount = memory.queueStats.pendingSummaries,
            atomicCount = memory.queueStats.pendingAtomicClaims,
            topicCount = memory.queueStats.pendingTopicClassifications,
            missedMediaCount = memory.queueStats.missedMediaFeedback,
            fieldBackfillCount = memory.queueStats.pendingFieldBackfills,
            failedCount = memory.failedCount,
            processing = processing && !memory.isGraphRebuilding && !memory.isProfileCleaning,
            status = memory.processorStatus,
            modelName = extractionModelFile?.name,
            canProcess = canProcess,
            requiredModelsReady = requiredModelsReady,
            onProcess = memoryViewModel::processPending
        )

        CollapsibleDebugSection("1단계 결과물", "추출된 atomic memory ${memory.graphClaims.size}개 · Topic 연결 ${memory.graphAssignments.size}개") {
            memory.lastProcessResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            MonitoringCard(
                title = "추출된 atomic memory",
                emptyText = if (memory.isLoading) "메모리를 불러오는 중이에요." else "아직 추출된 메모리가 없어요.",
                isEmpty = memory.claims.isEmpty()
            ) {
                memory.claims.take(15).forEachIndexed { index, claim ->
                    ExtractedMemoryRow(claim)
                    if (index != memory.claims.take(15).lastIndex) HorizontalDivider()
                }
            }
            MonitoringCard(
                title = "최근 추출 작업",
                emptyText = if (memory.isLoading) "작업 내역을 불러오는 중이에요." else "아직 등록된 작업이 없어요.",
                isEmpty = memory.pending.isEmpty()
            ) {
                memory.pending.take(6).forEachIndexed { index, item ->
                    PendingJobRow(item)
                    if (index != memory.pending.take(6).lastIndex) HorizontalDivider()
                }
            }
        }

        MemoryStageCard(
            title = "2. 메모리 그래프 정리 작업",
            description = "이미 그래프에 추가된 사실의 L2 주제를 병합하고 L3 사실의 중복·상충·대체 관계를 정리합니다.",
            buttonLabel = "메모리 그래프 정리",
            enabled = memory.graphAssignments.isNotEmpty() && !processing && !engineBusy &&
                !embeddingBusy && conversationModelFile != null,
            running = memory.isGraphRebuilding,
            status = memory.processorStatus,
            onClick = memoryViewModel::cleanGraph
        )
        CollapsibleDebugSection("2단계 결과물", "L1 → L2 → L3 · 연결 ${memory.graphAssignments.size}개 · 관계 ${memory.graphRelations.size}개") {
            memory.lastGraphCleaningResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            memory.graphBeforeRebuild?.let { before ->
                CollapsibleDebugSection("정리 전", before.summary) {
                    GraphSnapshotContent(before.claims, before.assignments, before.aliases, before.relations)
                }
            }
            memory.graphAfterRebuild?.let { after ->
                CollapsibleDebugSection("정리 후", after.summary) {
                    GraphSnapshotContent(after.claims, after.assignments, after.aliases, after.relations)
                }
            }
            GraphSnapshotContent(memory.graphClaims, memory.graphAssignments,
                memory.graphAliases, memory.graphRelations)
            memory.graphRebuildClassificationTrace?.let { trace ->
                CollapsibleDebugSection("그래프 모델 출력", "L2·L3 정리 결과와 오류") {
                    SelectionContainer { Text(trace, style = MaterialTheme.typography.bodySmall) }
                }
            }
            MonitoringCard(
                title = "그래프에 연결된 필드 사실",
                emptyText = if (memory.isLoading) "발화 기록을 불러오는 중이에요." else "아직 저장된 발화 기록이 없어요.",
                isEmpty = memory.fieldRecords.isEmpty()
            ) {
                val statements = memory.fieldRecords.groupBy { it.id }.values.take(15)
                statements.forEachIndexed { index, records ->
                    StatementRow(records)
                    if (index != statements.lastIndex) HorizontalDivider()
                }
            }
        }

        MemoryStageCard(
            title = "3. 프로필 생성 작업",
            description = "개별 사실에서 current·preference를 만들고, 중복·상충·대체 관계와 확인된 History 정보를 반영합니다.",
            buttonLabel = "프로필 생성·갱신",
            enabled = !processing && !engineBusy && !embeddingBusy,
            running = memory.isProfileCleaning,
            status = memory.processorStatus,
            onClick = memoryViewModel::refreshProfiles
        )
        CollapsibleDebugSection("3단계 결과물", "current · preference · History 필드 사실") {
            memory.lastProfileCleaningResult?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            ProfileCleaningCard(
                entries = memory.profileEntries,
                fieldRecords = memory.fieldRecords,
                hasAssignments = memory.graphAssignments.isNotEmpty()
            )
        }
        CollapsibleDebugSection(
            "최종 주입 기억 · 최근 모델 요청",
            lastInjectedProfileSource.ifBlank { "아직 모델 요청 없음" }
        ) {
            Text(
                "일반 대화는 L3 전체에서 관련 기억을 검색합니다. 추천 요청은 추천용 프로필을 사용합니다. 아래는 마지막 요청에 실제 전달된 내용입니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (lastInjectedProfile.isBlank()) {
                Text(
                    if (lastInjectedProfileSource.isBlank()) "최근 모델 요청이 없어요."
                    else "${lastInjectedProfileSource} 요청에는 주입된 기억이 없어요.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                SelectionContainer {
                    Text(lastInjectedProfile, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        CollapsibleDebugSection("L3 검색 후보별 점수", "유사도 · 선택·제외 이유 · 실제 주입 여부") {
            SelectionContainer {
                Text(lastMemorySearchDebug.ifBlank { "아직 L3 검색 결과가 없습니다." },
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        Text("처리 현황", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusMetric("대기", memory.pendingCount, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            StatusMetric("처리 중", memory.processingCount, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusMetric("완료", memory.doneCount, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            StatusMetric("실패", memory.failedCount, MaterialTheme.colorScheme.error, Modifier.weight(1f))
        }

    }
}

@Composable
private fun GraphSnapshotContent(
    claims: List<AtomicClaimSnapshot>,
    assignments: List<MemoryTopicAssignmentSnapshot>,
    aliases: List<MemoryTopicAliasEntity>,
    relations: List<MemoryClaimRelationEntity>
) {
    MemoryGraphCard(claims, assignments)
    val mergedAliases = aliases.filter { it.aliasKey != it.canonicalKey }
    if (mergedAliases.isNotEmpty()) {
        Text("L2 병합", style = MaterialTheme.typography.titleSmall)
        mergedAliases.forEach { alias ->
            Text("${alias.l1Key}/${alias.aliasKey} → ${alias.canonicalLabel}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (relations.isNotEmpty()) {
        Text("L3 관계", style = MaterialTheme.typography.titleSmall)
        val claimTexts = claims.associate { it.id to it.expression }
        relations.take(40).forEach { relation ->
            Text("${relation.relationType}: " +
                "${claimTexts[relation.sourceClaimId]?.take(35) ?: relation.sourceClaimId} → " +
                "${claimTexts[relation.targetClaimId]?.take(35) ?: relation.targetClaimId}",
                style = MaterialTheme.typography.bodySmall)
        }
        if (relations.size > 40) Text("나머지 ${relations.size - 40}개 관계는 표시하지 않았습니다.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CollapsibleDebugSection(
    title: String,
    summary: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "$title 접기" else "$title 펼치기")
            }
            if (expanded) {
                HorizontalDivider()
                content()
            }
        }
    }
}

@Composable
private fun MemoryStageCard(
    title: String,
    description: String,
    buttonLabel: String,
    enabled: Boolean,
    running: Boolean,
    status: MemoryProcessorStatus,
    onClick: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(if (running) "$buttonLabel 중…" else buttonLabel)
            }
            if (running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(status.label(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ProfileCleaningCard(
    entries: List<ProfileEntrySnapshot>,
    fieldRecords: List<ConversationFieldRecordSnapshot>,
    hasAssignments: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("사용자 프로필", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("L2 분류 없이 개별 사실에서 current·preference 프로필을 생성합니다. History 연결값은 확인된 기록에서만 가져오며, current는 유효 시각이 7일을 넘으면 확인 필요로 표시합니다.",
                style = MaterialTheme.typography.bodySmall)
            if (!hasAssignments) Text("주제 분류 없이도 프로필을 생성할 수 있습니다.",
                style = MaterialTheme.typography.bodySmall)
            if (entries.isEmpty()) {
                Text("아직 정리된 current·preference가 없습니다.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("활성 current ${entries.count { it.type == "current" && it.status == "active" }}개 · " +
                    "활성 preference ${entries.count { it.type == "preference" && it.status == "active" }}개 · " +
                    "확인 필요 ${entries.count { it.status == "stale" }}개 · " +
                    "상충 ${entries.count { it.status == "conflict" }}개 · " +
                    "이전 정보 ${entries.count { it.status == "superseded" }}개",
                    style = MaterialTheme.typography.bodySmall)
                entries.sortedWith(compareBy({ it.type }, { it.l1Label }, { it.l2Label }, { it.subject }))
                    .forEach { entry ->
                        HorizontalDivider()
                        val status = when (entry.status) {
                            "stale" -> "확인 필요"
                            "conflict" -> "상충"
                            "superseded" -> "이전 정보"
                            else -> "활성"
                        }
                        Text("${entry.type} · ${entry.l1Label.ifBlank { "미분류" }} · $status",
                            style = MaterialTheme.typography.labelMedium)
                        Text("${entry.subject}: ${entry.statement}", style = MaterialTheme.typography.bodyMedium)
                        Text("근거 memory ${entry.sourceClaimIds.size}개 · " +
                            "기준 시각 ${entry.latestSourceMessageAt?.let(::formatTime) ?: "확인 불가"}",
                            style = MaterialTheme.typography.bodySmall)
                        if (entry.type == "current" && entry.status != "superseded") {
                            Text("다음 확인: ${entry.nextReviewAt?.let(::formatTime) ?: "즉시"}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
            }
            HorizontalDivider()
            Text("History 필드 사실 · 자동 반영", style = MaterialTheme.typography.titleSmall)
            val grouped = remember(fieldRecords) { HistoryFieldProfile.group(
                fieldRecords.filter { it.hasHistoryData }, System.currentTimeMillis()) }
            val labels = mapOf("WEATHER" to "날씨", "LOCATION" to "장소", "MEDIA" to "음악",
                "ROUTE" to "경로", "WALK" to "산책")
            grouped.forEach { (field, facts) ->
                Text("${labels[field] ?: field} · 최근 ${facts.size}건", style = MaterialTheme.typography.labelMedium)
                facts.forEach { fact ->
                    Text("• ${fact.expression}", style = MaterialTheme.typography.bodySmall)
                    fact.linkedHistoryTarget?.takeIf { fact.hasHistoryData }?.let { target ->
                        Text("연결된 대상: $target", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text("${formatTime(fact.sourceMessageCreatedAt)} · ${if (fact.hasHistoryData) "History 데이터 있음" else "History 데이터 없음"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MemoryActionCard(
    pendingCount: Int,
    summaryCount: Int,
    atomicCount: Int,
    topicCount: Int,
    missedMediaCount: Int,
    fieldBackfillCount: Int,
    failedCount: Int,
    processing: Boolean,
    status: MemoryProcessorStatus,
    modelName: String?,
    canProcess: Boolean,
    requiredModelsReady: Boolean,
    onProcess: () -> Unit
) {
    val statusColor = when {
        processing -> MaterialTheme.colorScheme.tertiary
        pendingCount > 0 || topicCount > 0 || missedMediaCount > 0 ||
            fieldBackfillCount > 0 || failedCount > 0 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("1. 메모리 추출 및 정리 작업", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Text("대화 발화에서 atomic memory를 추출하고 L1·L2 Topic에 연결합니다. 실패 작업도 함께 재시도합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(statusColor, CircleShape))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            when {
                                processing -> "메모리 정리 중"
                                pendingCount > 0 || topicCount > 0 || missedMediaCount > 0 ||
                                    fieldBackfillCount > 0 || failedCount > 0 -> "정리할 메모리가 있어요"
                                else -> "메모리가 정리된 상태예요"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = statusColor
                        )
                    }
                    Text(
                        if (pendingCount + topicCount + missedMediaCount + fieldBackfillCount + failedCount > 0)
                            "${pendingCount + topicCount + missedMediaCount + fieldBackfillCount + failedCount}개의 작업 확인 필요"
                        else "대기 중인 작업 없음",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WorkTypeBadge("대화 요약", summaryCount)
                WorkTypeBadge("턴 메모리", atomicCount)
                WorkTypeBadge("Topic 분류", topicCount)
                if (missedMediaCount > 0) WorkTypeBadge("누락 미디어", missedMediaCount)
                if (fieldBackfillCount > 0) WorkTypeBadge("필드 사실 연결", fieldBackfillCount)
                if (failedCount > 0) WorkTypeBadge("실패 재시도", failedCount)
            }

            if (processing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    if (status is MemoryProcessorStatus.Idle) "대화 요약을 정리하는 중…" else status.label(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(onClick = onProcess, enabled = canProcess, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (processing) "추출 및 연결 중…" else "메모리 추출 및 정리")
            }

            Text(
                when {
                    !requiredModelsReady -> "필요한 대화·메모리 정리 모델을 설정에서 선택해주세요."
                    pendingCount + topicCount + missedMediaCount + fieldBackfillCount + failedCount == 0 ->
                        "새 대화가 쌓이면 이곳에서 그래프 연결까지 처리할 수 있어요."
                    else -> "요약·추출·Topic 연결을 처리해요. · ${modelName ?: "추출 모델 대기 중"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WorkTypeBadge(label: String, count: Int) {
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(
            "$label $count",
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StatusMetric(label: String, count: Int, accent: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(7.dp).background(accent, CircleShape))
            Text("$count", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MonitoringCard(
    title: String,
    emptyText: String,
    isEmpty: Boolean,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (isEmpty) {
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
            }
        }
    }
}

@Composable
private fun PendingJobRow(item: PendingExtractionSnapshot) {
    val statusColor = when (item.status) {
        "done" -> MaterialTheme.colorScheme.secondary
        "failed" -> MaterialTheme.colorScheme.error
        "processing" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(8.dp), color = statusColor.copy(alpha = 0.14f)) {
                Text(
                    item.status.statusLabel(),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (item.triggerReason == "conversation_summary") "대화 요약" else "턴 메모리 추출",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(formatTime(item.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            buildString {
                append(if (item.historyId == null) "History 미연결" else "History 연결됨")
                if (item.attemptCount > 0) append(" · 시도 ${item.attemptCount}회")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        item.lastError?.takeIf(String::isNotBlank)?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ExtractedMemoryRow(claim: AtomicClaimSnapshot) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    claim.topic,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(claim.profileType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatTime(claim.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(claim.expression, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (claim.historyFields.isNotEmpty()) {
            Text(
                claim.historyFields.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatementRow(records: List<ConversationFieldRecordSnapshot>) {
    val record = records.first()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(record.topic,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(formatTime(record.sourceMessageCreatedAt), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(record.expression, style = MaterialTheme.typography.bodyMedium)
        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
            Text(records.map { it.field }.distinct().joinToString(" · "),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
        Text(records.distinctBy { it.field to it.fieldValue }.joinToString(" · ") { "${it.field}: ${it.fieldValue}" },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        records.mapNotNull { it.linkedHistoryTarget }.distinct().forEach { target ->
            Text(
                "연결된 대상: $target",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Text(
            "사용자 발화 · ${if (records.none { it.historyId != null }) "기록 미연결" else "기록 연결됨"} · 근거: ${record.sourceEvidence}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}

private fun String.statusLabel(): String = when (this) {
    "done" -> "완료"
    "failed" -> "실패"
    "processing" -> "처리 중"
    else -> "대기"
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM.dd HH:mm", Locale.KOREA).format(Date(timestamp))

private fun MemoryProcessorStatus.label(): String = when (this) {
    MemoryProcessorStatus.Idle -> "준비됨"
    is MemoryProcessorStatus.Switching -> "정리 모델을 불러오는 중…"
    is MemoryProcessorStatus.Processing -> "${completed + 1}/$total 턴 처리 중…"
    is MemoryProcessorStatus.Classifying -> "${completed + 1}/$total Topic 분류 중…"
    is MemoryProcessorStatus.Profiling -> "${completed + 1}/$total profile_type 재분류 중…"
    is MemoryProcessorStatus.ReclassifyingTopics -> "${completed + 1}/$total Topic 재분류 중…"
    is MemoryProcessorStatus.CleaningProfiles -> "${completed + 1}/$total 사실 프로필 정리 중…"
    is MemoryProcessorStatus.CleaningGraph -> "${completed + 1}/$total $level 그래프 정리 중: $label"
    is MemoryProcessorStatus.Restoring -> "이전 대화 모델을 복원하는 중…"
}
