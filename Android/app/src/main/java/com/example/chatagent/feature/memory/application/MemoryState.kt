package com.example.chatagent.feature.memory.application

import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.EpisodeSummarySnapshot
import com.example.chatagent.feature.memory.domain.MemoryQueueStats
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.domain.MessageContextLinkSnapshot
import com.example.chatagent.feature.memory.domain.PendingExtractionSnapshot
import com.example.chatagent.feature.memory.domain.ProfileEntrySnapshot
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus

data class MemoryState(
    val isMemoryProcessing: Boolean = false,
    val memoryInspector: MemoryManagementState = MemoryManagementState()
)

data class MemoryManagementState(
    val pending: List<PendingExtractionSnapshot> = emptyList(),
    val queueStats: MemoryQueueStats = MemoryQueueStats(),
    val claims: List<AtomicClaimSnapshot> = emptyList(),
    val fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList(),
    val graphClaims: List<AtomicClaimSnapshot> = emptyList(),
    val graphAssignments: List<MemoryTopicAssignmentSnapshot> = emptyList(),
    val graphAliases: List<MemoryTopicAliasEntity> = emptyList(),
    val graphRelations: List<MemoryClaimRelationEntity> = emptyList(),
    val profileEntries: List<ProfileEntrySnapshot> = emptyList(),
    val summaries: List<EpisodeSummarySnapshot> = emptyList(),
    val contextLinks: List<MessageContextLinkSnapshot> = emptyList(),
    val isLoading: Boolean = false,
    val lastProcessResult: String? = null,
    val isProfileReclassifying: Boolean = false,
    val lastProfileReclassificationResult: String? = null,
    val isTopicReclassifying: Boolean = false,
    val lastTopicReclassificationResult: String? = null,
    val lastGraphCleaningResult: String? = null,
    val lastGraphRebuildResult: String? = null,
    val isGraphRebuilding: Boolean = false,
    val graphBeforeRebuild: GraphRebuildSnapshot? = null,
    val graphAfterRebuild: GraphRebuildSnapshot? = null,
    val graphRebuildClassificationTrace: String? = null,
    val isProfileCleaning: Boolean = false,
    val lastProfileCleaningResult: String? = null,
    val processorStatus: MemoryProcessorStatus = MemoryProcessorStatus.Idle
) {
    val pendingCount get() = queueStats.pending
    val processingCount get() = queueStats.processing
    val doneCount get() = queueStats.done
    val failedCount get() = queueStats.failed
}
