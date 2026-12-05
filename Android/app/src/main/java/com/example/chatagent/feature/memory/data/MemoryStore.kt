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

/** Memory queries, durable processing queue, and source-message reads. */
interface MemoryStore {
    suspend fun getRouteUtterancesForHistory(historyId: String): List<com.example.chatagent.feature.memory.data.db.RouteUtteranceWithMemories> = emptyList()
    suspend fun getUnresolvedRouteUtterances(): List<com.example.chatagent.feature.memory.data.db.RouteUtteranceWithMemories> = emptyList()
    suspend fun deleteAllExtractedMemory(): Unit
    suspend fun attachPendingExtractionHistory(sourceMessageId: String, historyId: String): Unit
    suspend fun saveMessageEntityLinks(messageId: String,
        links: List<ContextEntityRef>): Unit
    suspend fun getMessageEntityLinks(messageId: String): List<ContextEntityRef>
    suspend fun enqueuePendingExtraction(conversationId: String,
        sourceMessageId: String,
        historyId: String?,
        triggerReason: String): Unit
    suspend fun recoverStaleProcessing(staleAfterMs: Long = 5 * 60 * 1_000L): Int
    suspend fun getRecentExtractions(limit: Int = 20): List<PendingExtractionEntity>
    suspend fun getQueueStats(): MemoryQueueStats
    suspend fun retryFailedExtractions(): Int
    suspend fun getPendingConversationSummaries(limit: Int = 20): List<PendingExtractionEntity>
    suspend fun getPendingConversationSummary(sourceMessageId: String): PendingExtractionEntity? =
        getPendingConversationSummaries(20).firstOrNull { it.sourceMessageId == sourceMessageId }
    suspend fun markExtractionProcessing(id: String): Boolean
    suspend fun requeueExtraction(id: String, reason: String): Unit
    suspend fun completeConversationSummary(taskId: String, historyId: String, summary: String, dateLabel: String): Unit
    suspend fun markExtractionDone(id: String): Unit
    suspend fun markExtractionFailed(id: String, error: String): Unit
    suspend fun getAtomicClaimsForHistory(historyId: String): List<AtomicClaimEntity>
    suspend fun getAtomicClaimsForMedia(mediaId: String): List<AtomicClaimEntity>
    suspend fun getRecentAtomicClaims(limit: Int = 20): List<AtomicClaimEntity>
    suspend fun getRecentFieldRecords(limit: Int = 30): List<ConversationFieldRecordSnapshot>
    suspend fun getProfileFieldRecords(limitPerField: Int = 40): List<ConversationFieldRecordSnapshot> =
        getRecentFieldRecords(limitPerField * 5)
    suspend fun getRecentWeatherFieldRecords(limit: Int = 100): List<ConversationFieldRecordSnapshot> = emptyList()
    suspend fun getRouteFieldRecordsForHistories(historyIds: List<String>, limit: Int = 20): List<ConversationFieldRecordSnapshot> = emptyList()
    suspend fun getEffectiveClaimTimes(ids: List<String>): Map<String, Long> =
        getAllAtomicClaims().filter { it.id in ids }.associate { it.id to it.createdAt }
    suspend fun getAllAtomicClaims(): List<AtomicClaimEntity>
    suspend fun getTopicAssignments(): List<MemoryTopicAssignmentEntity>
    suspend fun getTopicAliases(): List<MemoryTopicAliasEntity> = emptyList()
    suspend fun getClaimRelations(): List<MemoryClaimRelationEntity> = emptyList()
    suspend fun getProfileEntries(): List<ProfileEntryEntity> = emptyList()
    suspend fun getRecentEpisodeSummaries(limit: Int = 10): List<EpisodeSummaryEntity>
    suspend fun getEpisodeSummaryForHistory(historyId: String): EpisodeSummaryEntity?
    suspend fun getRecentContextLinks(limit: Int = 20): List<MessageContextLinkEntity>
    suspend fun getMessages(conversationId: String): List<ChatMessageEntity>
}
