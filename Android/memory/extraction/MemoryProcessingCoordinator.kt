package com.example.chatagent.feature.memory.extraction

import com.example.chatagent.capability.ai.performance.PipelinePerformance
import kotlinx.coroutines.coroutineScope

/** Includes model switching, persistence and cleanup in graph E2E time. */
class MemoryProcessingCoordinator(private val processor: MemoryBatchProcessor) {
    val status = processor.status
    private val performance = PipelinePerformance.shared
    private suspend fun measured(label: String, block: suspend () -> MemoryProcessingReport): MemoryProcessingReport = coroutineScope {
        val id = performance.begin("graph", label, "작업")
        performance.phase(id, "준비 / 큐 조회")
        try {
            val report = block()
            performance.finish(id, if (report.failed + report.classificationFailed > 0) "일부 실패" else report.message,
                report.succeeded + report.classified)
            report
        } catch (error: Throwable) {
            performance.finish(id, if (error is kotlinx.coroutines.CancellationException) "취소" else "실패", 0)
            throw error
        }
    }
    suspend fun processBatch(maxItems: Int) = measured("추출 → 그래프 구축") { processor.processPendingBatch(maxItems.coerceIn(1, 20)) }
    suspend fun processOneIfReady(): Boolean {
        val report = processBatch(1)
        return report.succeeded > 0 || report.classified > 0
    }
    suspend fun reclassifyProfiles() = measured("프로필 재분류") { processor.reclassifyProfiles() }
    suspend fun reclassifyTopics() = measured("Topic 재분류") { processor.reclassifyTopics() }
    suspend fun rebuildTopicAssignmentsFromAtomic() = measured("그래프 재구축") { processor.rebuildTopicAssignmentsFromAtomic() }
    suspend fun cleanGraph(onlyL1Keys: Set<String>? = null) = measured("L2 → L3 그래프 정리") { processor.cleanGraph(onlyL1Keys) }
    suspend fun refreshProfiles(onlyTopics: Set<Pair<String, String>>? = null) = measured("그래프 기반 프로필 갱신") { processor.refreshProfiles(onlyTopics) }
}
