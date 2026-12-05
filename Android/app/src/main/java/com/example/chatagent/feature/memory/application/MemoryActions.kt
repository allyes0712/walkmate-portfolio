package com.example.chatagent.feature.memory.application

import com.example.chatagent.feature.memory.domain.toSnapshot
import com.example.chatagent.feature.memory.domain.withLinkedHistoryTargets
import com.example.chatagent.feature.memory.classification.ProfileHistoryEvidence

import kotlinx.coroutines.CancellationException

internal fun MemoryRuntime.refreshMemoryInspector(context: MemoryInspectionScope? = null) {
        if (context != null) inspectionContext = context
        launchOperation {
            val targetContext = inspectionContext
            updateState { state ->
                state.copy(
                    memoryInspector = state.memoryInspector.copy(
                        isLoading = true
                    )
                )
            }
            try {
                val snapshot = memoryInspectorCoordinator.load(targetContext)
                val histories = historyRecords()
                val historiesById = histories.associateBy { it.id }
                val fieldRecords = snapshot.fieldRecords.withLinkedHistoryTargets(histories)
                val claimsWithFieldHistory = fieldRecords.filter { it.hasHistoryData }
                    .mapTo(hashSetOf()) { it.id }
                fun claimSnapshot(claim: com.example.chatagent.feature.memory.data.db.AtomicClaimEntity) =
                    claim.toSnapshot().copy(hasHistoryData = claim.id in claimsWithFieldHistory ||
                        ProfileHistoryEvidence.forClaim(claim, historiesById[claim.historyId]) != null)
                updateState { state ->
                    state.copy(
                        memoryInspector = state.memoryInspector.copy(
                            pending = snapshot.pending.map { it.toSnapshot() },
                            queueStats = snapshot.queueStats,
                            claims = snapshot.claims.map(::claimSnapshot),
                            fieldRecords = fieldRecords,
                            graphClaims = snapshot.graphClaims.map(::claimSnapshot),
                            graphAssignments = snapshot.graphAssignments.map { it.toSnapshot() },
                            graphAliases = snapshot.graphAliases,
                            graphRelations = snapshot.graphRelations,
                            profileEntries = snapshot.profileEntries.map { it.toSnapshot() },
                            summaries = snapshot.summaries.map { it.toSnapshot() },
                            contextLinks = snapshot.contextLinks.map { it.toSnapshot() }
                        )
                    )
                }
            } finally {
                updateState { state ->
                    state.copy(memoryInspector = state.memoryInspector.copy(isLoading = false))
                }
            }
        }
    }

internal fun MemoryRuntime.processNextPendingExtraction() {
        if (uiState.value.isMemoryProcessing) return
        updateState { it.copy(isMemoryProcessing = true) }
        launchOperation {
            updateState { state ->
                state.copy(memoryInspector = state.memoryInspector.copy(isLoading = true, lastProcessResult = null))
            }
            try {
                val report = memoryProcessingCoordinator.processBatch(5)
                refreshMemoryInspector()
                updateState { state ->
                    state.copy(memoryInspector = state.memoryInspector.copy(
                        lastProcessResult = report.message))
                }
            } finally {
                updateState { state ->
                    state.copy(isMemoryProcessing = false, memoryInspector = state.memoryInspector.copy(isLoading = false))
                }
            }
        }
    }

internal fun MemoryRuntime.processPendingMemoryUpdates() {
    if (uiState.value.isMemoryProcessing) return
    updateState { it.copy(isMemoryProcessing = true) }
    launchOperation {
        try {
            val retried = aiMemoryRepository.retryFailedExtractions()
            var summaryAttempted = 0
            var summarySucceeded = 0
            var summaryFailed = 0
            var extracted = 0
            var extractionFailed = 0
            var classified = 0
            var classificationFailed = 0
            var previous = aiMemoryRepository.getQueueStats()
            val maxRounds = ((previous.pending + previous.pendingTopicClassifications +
                previous.missedMediaFeedback + previous.pendingFieldBackfills +
                MemoryRuntime.AUTOMATIC_BATCH_SIZE - 1) /
                MemoryRuntime.AUTOMATIC_BATCH_SIZE).coerceAtLeast(1) + 1
            for (round in 0 until maxRounds) {
                if (round > 0 && previous.pending + previous.pendingTopicClassifications +
                    previous.missedMediaFeedback + previous.pendingFieldBackfills == 0) break
                val summary = processPendingConversationSummaries(MemoryRuntime.AUTOMATIC_BATCH_SIZE)
                val report = memoryProcessingCoordinator.processBatch(MemoryRuntime.AUTOMATIC_BATCH_SIZE)
                summaryAttempted += summary.attempted
                summarySucceeded += summary.succeeded
                summaryFailed += summary.failed
                extracted += report.succeeded
                extractionFailed += report.failed
                classified += report.classified
                classificationFailed += report.classificationFailed
                val next = aiMemoryRepository.getQueueStats()
                val beforeCount = previous.pending + previous.pendingTopicClassifications +
                    previous.missedMediaFeedback + previous.pendingFieldBackfills
                val afterCount = next.pending + next.pendingTopicClassifications +
                    next.missedMediaFeedback + next.pendingFieldBackfills
                previous = next
                if (afterCount >= beforeCount) break
            }
            updateState { state ->
                state.copy(
                    isMemoryProcessing = false,
                    memoryInspector = state.memoryInspector.copy(
                        lastProcessResult = listOfNotNull(
                            retried.takeIf { it > 0 }?.let { "실패 작업 ${it}건 재시도" },
                            "대화 요약 ${summaryAttempted}건: 성공 ${summarySucceeded}건 · 실패 ${summaryFailed}건",
                            "메모리 추출 성공 ${extracted}건 · 실패 ${extractionFailed}건 · " +
                                "L1·L2 그래프 연결 ${classified}건 · 분류 실패 ${classificationFailed}건",
                            "남은 대기 ${previous.pending}건 · Topic 분류 대기 ${previous.pendingTopicClassifications}건 · " +
                                "필드 사실 연결 대기 ${previous.pendingFieldBackfills}건 · " +
                                "실패 ${previous.failed}건"
                        ).joinToString("\n")
                    )
                )
            }
            refreshMemoryInspector()
        } finally {
            updateState { it.copy(isMemoryProcessing = false) }
        }
    }
}

internal fun MemoryRuntime.cleanMemoryGraph() {
    if (uiState.value.isMemoryProcessing) return
    if (models.getConversationModelFile() == null) {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            lastGraphCleaningResult = "그래프 정리에 사용할 대화 모델을 먼저 선택해주세요.")) }
        return
    }
    updateState { it.copy(isMemoryProcessing = true, memoryInspector = it.memoryInspector.copy(
        isGraphRebuilding = true, lastGraphCleaningResult = null,
        graphBeforeRebuild = null, graphAfterRebuild = null,
        graphRebuildClassificationTrace = null)) }
    launchOperation {
        try {
            val before = snapshotMemoryGraph()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(graphBeforeRebuild = before)) }
            val graph = memoryProcessingCoordinator.cleanGraph()
            val after = snapshotMemoryGraph()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                graphAfterRebuild = after,
                graphRebuildClassificationTrace = graph.classificationTrace,
                lastGraphCleaningResult = listOfNotNull(graph.message, after.changesFrom(before)).joinToString("\n"))) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastGraphCleaningResult = "그래프 정리 오류: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false,
                memoryInspector = it.memoryInspector.copy(isGraphRebuilding = false)) }
            refreshMemoryInspector()
        }
    }
}

/** Rebuild the graph from atomic memories and any field-only facts missing their atomic mirror. */
internal fun MemoryRuntime.rebuildMemoryGraphFromAtomic() {
    if (uiState.value.isMemoryProcessing ||
        gate.isBusy) return
    if (models.getConversationModelFile() == null) {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            lastGraphRebuildResult = "그래프 재구축에 사용할 대화 모델을 먼저 선택해주세요.")) }
        return
    }
    updateState { it.copy(isMemoryProcessing = true, memoryInspector = it.memoryInspector.copy(
        isGraphRebuilding = true, lastGraphRebuildResult = null,
        graphBeforeRebuild = null, graphAfterRebuild = null,
        graphRebuildClassificationTrace = null)) }
    launchOperation {
        try {
            val before = snapshotMemoryGraph()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(graphBeforeRebuild = before)) }
            val classified = memoryProcessingCoordinator.rebuildTopicAssignmentsFromAtomic()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                graphRebuildClassificationTrace = classified.classificationTrace)) }
            val cleaned = if (classified.succeeded > 0 && classified.failed == 0)
                memoryProcessingCoordinator.cleanGraph() else null
            if (!cleaned?.classificationTrace.isNullOrBlank()) {
                updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                    graphRebuildClassificationTrace = listOfNotNull(
                        classified.classificationTrace,
                        cleaned?.classificationTrace?.let { trace -> "L2·L3 정리 출력\n$trace" }
                    ).joinToString("\n\n"))) }
            }
            val after = snapshotMemoryGraph()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                graphAfterRebuild = after,
                lastGraphRebuildResult = listOfNotNull(classified.message, cleaned?.message,
                    after.changesFrom(before), "필드 사실에 대응하는 atomic memory가 없으면 추가합니다. 프로필은 변경하지 않았습니다.").joinToString("\n"))) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastGraphRebuildResult = "그래프 재구축 오류: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false,
                memoryInspector = it.memoryInspector.copy(isGraphRebuilding = false)) }
            refreshMemoryInspector()
        }
    }
}

private suspend fun MemoryRuntime.snapshotMemoryGraph(): GraphRebuildSnapshot = GraphRebuildSnapshot.from(
    aiMemoryRepository.getAllAtomicClaims(), aiMemoryRepository.getTopicAssignments(),
    aiMemoryRepository.getTopicAliases(), aiMemoryRepository.getClaimRelations())

internal fun MemoryRuntime.refreshMemoryProfiles() {
    if (uiState.value.isMemoryProcessing ||
        gate.isBusy) return
    updateState { it.copy(isMemoryProcessing = true, memoryInspector = it.memoryInspector.copy(
        isProfileCleaning = true, lastProfileCleaningResult = null)) }
    launchOperation {
        try {
            val report = memoryProcessingCoordinator.refreshProfiles()
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastProfileCleaningResult = report.message)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProfileCleaningResult = "프로필 정리 오류: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false, memoryInspector = it.memoryInspector.copy(isProfileCleaning = false)) }
            refreshMemoryInspector()
        }
    }
}

internal fun MemoryRuntime.retryFailedMemoryUpdates() {
    if (uiState.value.isMemoryProcessing) return
    val stats = uiState.value.memoryInspector.queueStats
    if (stats.failed == 0) return
    if ((stats.failedAtomicClaims > 0 && models.getExtractionModelFile() == null) ||
        (stats.failedSummaries > 0 && models.getConversationModelFile() == null)) {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            lastProcessResult = "실패 작업에 필요한 메모리 추출·대화 모델을 먼저 선택해주세요.")) }
        return
    }
    updateState { it.copy(isMemoryProcessing = true,
        memoryInspector = it.memoryInspector.copy(lastProcessResult = null)) }
    launchOperation {
        try {
            val retried = aiMemoryRepository.retryFailedExtractions()
            if (retried == 0) {
                updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                    lastProcessResult = "원문이 삭제된 실패 작업을 정리했습니다. 다시 시도할 작업은 없습니다.")) }
            } else {
                val pending = aiMemoryRepository.getQueueStats().pending
                val batches = maxOf(1, (pending + 19) / 20)
                var summarySucceeded = 0
                var extractionSucceeded = 0
                val affectedTopics = mutableSetOf<Pair<String, String>>()
                val classifiedL1Keys = mutableSetOf<String>()
                var lastBatch = ""
                repeat(batches) {
                    val summary = processPendingConversationSummaries(20)
                    val extraction = memoryProcessingCoordinator.processBatch(20)
                    summarySucceeded += summary.succeeded
                    extractionSucceeded += extraction.succeeded
                    affectedTopics += extraction.affectedTopics
                    classifiedL1Keys += extraction.classifiedL1Keys
                    lastBatch = extraction.message
                }
                val graph = classifiedL1Keys.takeIf { it.isNotEmpty() }
                    ?.let { memoryProcessingCoordinator.cleanGraph(it) }
                val cleaning = if (affectedTopics.isNotEmpty() || graph?.affectedTopics?.isNotEmpty() == true)
                    memoryProcessingCoordinator.refreshProfiles(affectedTopics + graph?.affectedTopics.orEmpty()).message else null
                val remaining = aiMemoryRepository.getQueueStats()
                updateState { it.copy(memoryInspector = it.memoryInspector.copy(lastProcessResult =
                    "실패 ${retried}건 재시도 · 요약 성공 ${summarySucceeded}건 · 추출 성공 ${extractionSucceeded}건" +
                        " · 남은 실패 ${remaining.failed}건\n$lastBatch" +
                        (graph?.let { "\n${it.message}" } ?: "") +
                        (cleaning?.let { "\n$it" } ?: ""))) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProcessResult = "실패 작업 재시도 중단: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false) }
            refreshMemoryInspector()
        }
    }
}

internal fun MemoryRuntime.reclassifyMemoryProfiles() {
    if (uiState.value.isMemoryProcessing ||
        uiState.value.memoryInspector.isProfileReclassifying) return
    if (models.getConversationModelFile() == null) {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            lastProfileReclassificationResult = "대화 모델을 먼저 선택해주세요.")) }
        return
    }
    updateState { it.copy(isMemoryProcessing = true, memoryInspector = it.memoryInspector.copy(
        isProfileReclassifying = true, lastProfileReclassificationResult = null)) }
    launchOperation {
        try {
            val report = memoryProcessingCoordinator.reclassifyProfiles()
            val graph = if (report.succeeded > 0) memoryProcessingCoordinator.cleanGraph().message else null
            val cleaning = if (report.succeeded > 0)
                memoryProcessingCoordinator.refreshProfiles().message else null
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProfileReclassificationResult = listOfNotNull(report.message, graph, cleaning).joinToString("\n"))) }
        } catch (cancelled: CancellationException) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProfileReclassificationResult = "재분류가 중단되었습니다. 완료된 항목은 저장됐으며 다시 실행할 수 있습니다.")) }
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastProfileReclassificationResult = "재분류 오류: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false, memoryInspector = it.memoryInspector.copy(isProfileReclassifying = false)) }
            refreshMemoryInspector()
        }
    }
}

internal fun MemoryRuntime.reclassifyMemoryTopics() {
    if (uiState.value.isMemoryProcessing ||
        uiState.value.memoryInspector.isTopicReclassifying) return
    if (models.getConversationModelFile() == null) {
        updateState { it.copy(memoryInspector = it.memoryInspector.copy(
            lastTopicReclassificationResult = "대화 모델을 먼저 선택해주세요.")) }
        return
    }
    updateState { it.copy(isMemoryProcessing = true, memoryInspector = it.memoryInspector.copy(
        isTopicReclassifying = true, lastTopicReclassificationResult = null)) }
    launchOperation {
        try {
            val report = memoryProcessingCoordinator.reclassifyTopics()
            val graph = if (report.succeeded > 0) memoryProcessingCoordinator.cleanGraph().message else null
            val cleaning = if (report.succeeded > 0)
                memoryProcessingCoordinator.refreshProfiles().message else null
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastTopicReclassificationResult = listOfNotNull(report.message, graph, cleaning).joinToString("\n"))) }
        } catch (cancelled: CancellationException) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastTopicReclassificationResult = "Topic 재분류가 중단되었습니다. 완료된 항목은 저장됐으며 다시 실행할 수 있습니다.")) }
            throw cancelled
        } catch (error: Exception) {
            updateState { it.copy(memoryInspector = it.memoryInspector.copy(
                lastTopicReclassificationResult = "Topic 재분류 오류: ${error.message}")) }
        } finally {
            updateState { it.copy(isMemoryProcessing = false, memoryInspector = it.memoryInspector.copy(isTopicReclassifying = false)) }
            refreshMemoryInspector()
        }
    }
}

