package com.example.chatagent.feature.memory.extraction

import kotlinx.coroutines.flow.StateFlow

interface MemoryBatchProcessor {
    val status: StateFlow<MemoryProcessorStatus>
    suspend fun processPendingBatch(maxItems: Int = 5): MemoryProcessingReport
    suspend fun processNextIfReady(): Boolean
    suspend fun reclassifyProfiles(): MemoryProcessingReport
    suspend fun reclassifyTopics(): MemoryProcessingReport
    suspend fun rebuildTopicAssignmentsFromAtomic(): MemoryProcessingReport
    suspend fun cleanGraph(onlyL1Keys: Set<String>? = null): MemoryProcessingReport
    suspend fun refreshProfiles(onlyTopics: Set<Pair<String, String>>? = null): MemoryProcessingReport
}
