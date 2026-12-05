package com.example.chatagent.feature.memory.application

import com.example.chatagent.feature.memory.data.MemoryStore
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.MemoryQueueStats

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.chat.data.db.MessageContextLinkEntity
import com.example.chatagent.feature.memory.data.db.PendingExtractionEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity

/**
 * Loads the memory-inspector data in one place.  The view model remains the
 * owner of UI state, while this coordinator owns the scope/deduplication
 * rules used by the inspector.
 */
data class MemoryInspectorSnapshot(
    val pending: List<PendingExtractionEntity>,
    val queueStats: MemoryQueueStats,
    val claims: List<AtomicClaimEntity>,
    val fieldRecords: List<ConversationFieldRecordSnapshot>,
    val graphClaims: List<AtomicClaimEntity>,
    val graphAssignments: List<MemoryTopicAssignmentEntity>,
    val graphAliases: List<MemoryTopicAliasEntity>,
    val graphRelations: List<MemoryClaimRelationEntity>,
    val profileEntries: List<ProfileEntryEntity>,
    val summaries: List<EpisodeSummaryEntity>,
    val contextLinks: List<MessageContextLinkEntity>
)

class MemoryInspectorCoordinator(
    private val repository: MemoryStore
) {
    suspend fun load(context: MemoryInspectionScope): MemoryInspectorSnapshot {
        val pending = repository.getRecentExtractions()
        val contextHistoryIds = (context.activeHistoryIds + context.candidateHistoryIds).distinct()

        // Context-scoped memories are shown first. Recent memories are kept as
        // a compact diagnostic tail, but never duplicate the scoped records.
        val contextClaims = contextHistoryIds.flatMap { historyId ->
            repository.getAtomicClaimsForHistory(historyId)
        }
        val claims = (contextClaims + repository.getRecentAtomicClaims())
            .distinctBy { it.id }
            .take(30)

        val contextSummaries = contextHistoryIds.mapNotNull { historyId ->
            repository.getEpisodeSummaryForHistory(historyId)
        }
        val summaries = (contextSummaries + repository.getRecentEpisodeSummaries())
            .distinctBy { it.id }
            .take(15)

        return MemoryInspectorSnapshot(
            pending = pending,
            queueStats = repository.getQueueStats(),
            claims = claims,
            fieldRecords = repository.getProfileFieldRecords(),
            graphClaims = repository.getAllAtomicClaims(),
            graphAssignments = repository.getTopicAssignments(),
            graphAliases = repository.getTopicAliases(),
            graphRelations = repository.getClaimRelations(),
            profileEntries = repository.getProfileEntries(),
            summaries = summaries,
            contextLinks = repository.getRecentContextLinks()
        )
    }
}
