package com.example.chatagent.feature.memory.data

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.MemoryQueueStats

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity

import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.chat.data.db.MessageContextLinkEntity
import com.example.chatagent.feature.memory.data.db.PendingExtractionEntity

import java.util.UUID

class RepositoryMemoryStore(private val repository: AiMemoryRepository) : MemoryStore {
    override suspend fun getRouteUtterancesForHistory(historyId: String) = repository.getRouteUtterancesForHistory(historyId)
    override suspend fun getUnresolvedRouteUtterances() = repository.getUnresolvedRouteUtterances()
    override suspend fun deleteAllExtractedMemory(): Unit { repository.deleteAllExtractedMemory() }
    override suspend fun attachPendingExtractionHistory(sourceMessageId: String, historyId: String): Unit { repository.attachPendingExtractionHistory(sourceMessageId, historyId) }
    override suspend fun saveMessageEntityLinks(messageId: String,
        links: List<ContextEntityRef>): Unit { repository.saveMessageEntityLinks(messageId, links) }
    override suspend fun getMessageEntityLinks(messageId: String): List<ContextEntityRef> =
        repository.getMessageEntityLinks(messageId)
    override suspend fun enqueuePendingExtraction(conversationId: String,
        sourceMessageId: String,
        historyId: String?,
        triggerReason: String): Unit { repository.enqueuePendingExtraction(conversationId, sourceMessageId, historyId, triggerReason) }
    override suspend fun recoverStaleProcessing(staleAfterMs: Long): Int = repository.recoverStaleProcessing(staleAfterMs)
    override suspend fun getRecentExtractions(limit: Int): List<PendingExtractionEntity> = repository.getRecentExtractions(limit)
    override suspend fun getQueueStats(): MemoryQueueStats = repository.getQueueStats()
    override suspend fun retryFailedExtractions(): Int = repository.retryFailedExtractions()
    override suspend fun getPendingConversationSummaries(limit: Int): List<PendingExtractionEntity> = repository.getPendingConversationSummaries(limit)
    override suspend fun getPendingConversationSummary(sourceMessageId: String): PendingExtractionEntity? =
        repository.getPendingConversationSummary(sourceMessageId)
    override suspend fun markExtractionProcessing(id: String): Boolean = repository.markExtractionProcessing(id)
    override suspend fun requeueExtraction(id: String, reason: String): Unit { repository.requeueExtraction(id, reason) }
    override suspend fun completeConversationSummary(taskId: String, historyId: String, summary: String, dateLabel: String) =
        repository.completeConversationSummary(taskId, historyId, summary, dateLabel)
    override suspend fun markExtractionDone(id: String): Unit { repository.markExtractionDone(id) }
    override suspend fun markExtractionFailed(id: String, error: String): Unit { repository.markExtractionFailed(id, error) }
    override suspend fun getAtomicClaimsForHistory(historyId: String): List<AtomicClaimEntity> = repository.getAtomicClaimsForHistory(historyId)
    override suspend fun getAtomicClaimsForMedia(mediaId: String): List<AtomicClaimEntity> = repository.getAtomicClaimsForMedia(mediaId)
    override suspend fun getRecentAtomicClaims(limit: Int): List<AtomicClaimEntity> = repository.getRecentAtomicClaims(limit)
    override suspend fun getRecentFieldRecords(limit: Int): List<ConversationFieldRecordSnapshot> = repository.getRecentFieldRecords(limit)
    override suspend fun getProfileFieldRecords(limitPerField: Int): List<ConversationFieldRecordSnapshot> =
        repository.getProfileFieldRecords(limitPerField)
    override suspend fun getRecentWeatherFieldRecords(limit: Int): List<ConversationFieldRecordSnapshot> =
        repository.getRecentWeatherFieldRecords(limit)
    override suspend fun getRouteFieldRecordsForHistories(historyIds: List<String>, limit: Int): List<ConversationFieldRecordSnapshot> =
        repository.getRouteFieldRecordsForHistories(historyIds, limit)
    override suspend fun getEffectiveClaimTimes(ids: List<String>) = repository.getEffectiveClaimTimes(ids)
    override suspend fun getAllAtomicClaims(): List<AtomicClaimEntity> = repository.getAllAtomicClaims()
    override suspend fun getTopicAssignments(): List<MemoryTopicAssignmentEntity> = repository.getTopicAssignments()
    override suspend fun getTopicAliases(): List<MemoryTopicAliasEntity> = repository.getTopicAliases()
    override suspend fun getClaimRelations(): List<MemoryClaimRelationEntity> = repository.getClaimRelations()
    override suspend fun getProfileEntries(): List<ProfileEntryEntity> = repository.getProfileEntries()
    override suspend fun getRecentEpisodeSummaries(limit: Int): List<EpisodeSummaryEntity> = repository.getRecentEpisodeSummaries(limit)
    override suspend fun getEpisodeSummaryForHistory(historyId: String): EpisodeSummaryEntity? = repository.getEpisodeSummaryForHistory(historyId)
    override suspend fun getRecentContextLinks(limit: Int): List<MessageContextLinkEntity> = repository.getRecentContextLinks(limit)
    override suspend fun getMessages(conversationId: String): List<ChatMessageEntity> = repository.getMessages(conversationId)
}
