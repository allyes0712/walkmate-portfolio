package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.data.ChatMemoryStore

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.MemoryQueueStats

import com.example.chatagent.feature.chat.context.HistoryContextLink
import com.example.chatagent.feature.chat.data.db.*
import com.example.chatagent.feature.memory.data.db.*
import com.example.chatagent.platform.database.conversation.*

internal class FakeMemory : ChatMemoryStore {
    val weatherFieldRecords = mutableListOf<ConversationFieldRecordSnapshot>()
    val routeFieldRecords = mutableListOf<ConversationFieldRecordSnapshot>()
    val atomicClaims = mutableListOf<AtomicClaimEntity>()
    val claimRelations = mutableListOf<MemoryClaimRelationEntity>()
    override suspend fun getClaimRelations() = claimRelations
    val profileEntries = mutableListOf<ProfileEntryEntity>()
    var history: FakeHistory? = null
    var failedExtractions = 0
    val recommendationEvents = mutableMapOf<String, String>()
    override suspend fun saveRecommendationEvent(messageId: String, payload: String) { recommendationEvents[messageId] = payload }
    override suspend fun getRecommendationEvents(messageIds: List<String>) = recommendationEvents.filterKeys { it in messageIds }
    val messages = mutableListOf<ChatMessageEntity>()
    val contextLinks = mutableListOf<MessageContextLinkEntity>()
    var latest: ConversationEntity? = null
    var pending: PendingHistorySelectionEntity? = null
    var queued = 0
    val pendingSummaries = mutableListOf<PendingExtractionEntity>()
    override suspend fun ensureConversation(conversationId: String,
        activeHistoryId: String?): Unit {}
    override suspend fun deleteAllConversationsAndQueue(): Unit {}
    override suspend fun deleteAllExtractedMemory(): Unit {}
    override suspend fun savePendingHistorySelection(conversationId: String,
        sourceMessageId: String,
        assistantMessageId: String,
        userText: String,
        candidateHistoryIds: List<String>): Unit {}
    override suspend fun getPendingHistorySelection(conversationId: String): PendingHistorySelectionEntity? = pending
    override suspend fun deletePendingHistorySelection(conversationId: String): Unit { pending = null }
    override suspend fun attachPendingExtractionHistory(sourceMessageId: String, historyId: String): Unit {}
    override suspend fun saveMessage(id: String,
        conversationId: String,
        role: String,
        text: String, photoUri: String?): String {
        messages.removeAll { it.id == id }
        messages.add(ChatMessageEntity(id, conversationId, role, text, 1L).also { it.photoUri = photoUri })
        return id
    }
    override suspend fun saveContextLinks(messageId: String,
        links: List<HistoryContextLink>) {
        contextLinks += links.map { MessageContextLinkEntity(java.util.UUID.randomUUID().toString(),
            messageId, it.historyId, it.linkType, it.confidence, 1L) }
    }
    override suspend fun getRecommendationRouteLinks(messageIds: List<String>): List<MessageContextLinkEntity> =
        contextLinks.filter { it.messageId in messageIds && it.linkType == "recommendation_route" }
    val entityLinks = mutableMapOf<String, List<ContextEntityRef>>()
    override suspend fun saveMessageEntityLinks(messageId: String,
        links: List<ContextEntityRef>): Unit { entityLinks[messageId] = links }
    override suspend fun getMessageEntityLinks(messageId: String): List<ContextEntityRef> =
        entityLinks[messageId].orEmpty()
    override suspend fun enqueuePendingExtraction(conversationId: String,
        sourceMessageId: String,
        historyId: String?,
        triggerReason: String): Unit {
        queued++
        if (triggerReason == "conversation_summary" && pendingSummaries.none { it.sourceMessageId == sourceMessageId }) {
            pendingSummaries += PendingExtractionEntity(
                "pending-$sourceMessageId", conversationId, sourceMessageId, historyId,
                triggerReason, "pending", 0, 1L, 1L, null
            )
        }
    }
    override suspend fun recoverStaleProcessing(staleAfterMs: Long): Int = 0
    override suspend fun getRecentExtractions(limit: Int): List<PendingExtractionEntity> = emptyList()
    override suspend fun getQueueStats(): MemoryQueueStats = MemoryQueueStats(
        pending = pendingSummaries.size,
        pendingSummaries = pendingSummaries.size,
        failed = failedExtractions
    )
    override suspend fun retryFailedExtractions(): Int = failedExtractions.also { failedExtractions = 0 }
    override suspend fun getPendingConversationSummaries(limit: Int): List<PendingExtractionEntity> = pendingSummaries.take(limit)
    override suspend fun markExtractionProcessing(id: String): Boolean = pendingSummaries.any { it.id == id }
    override suspend fun requeueExtraction(id: String, reason: String) {
        val index = pendingSummaries.indexOfFirst { it.id == id }
        if (index >= 0) pendingSummaries[index] = pendingSummaries[index].let { item ->
            PendingExtractionEntity(item.id, item.conversationId, item.sourceMessageId, item.historyId,
                item.triggerReason, "pending", item.attemptCount, item.createdAt, item.updatedAt, reason)
        }
    }
    override suspend fun completeConversationSummary(taskId: String, historyId: String, summary: String, dateLabel: String) {
        val target = requireNotNull(history)
        val old = target.getAllRecords().single { it.id == historyId }
        target.updateRecord(old.copy(note = com.example.chatagent.feature.memory.summary.ConversationMemoFormatter.append(old.note, summary, dateLabel)))
        markExtractionDone(taskId)
    }
    override suspend fun markExtractionDone(id: String) { pendingSummaries.removeAll { it.id == id } }
    override suspend fun markExtractionFailed(id: String, error: String) { pendingSummaries.removeAll { it.id == id } }
    override suspend fun getAtomicClaimsForHistory(historyId: String): List<AtomicClaimEntity> = emptyList()
    override suspend fun getAtomicClaimsForMedia(mediaId: String): List<AtomicClaimEntity> = emptyList()
    override suspend fun getRecentAtomicClaims(limit: Int): List<AtomicClaimEntity> = emptyList()
    override suspend fun getRecentFieldRecords(limit: Int): List<ConversationFieldRecordSnapshot> = emptyList()
    override suspend fun getRecentWeatherFieldRecords(limit: Int): List<ConversationFieldRecordSnapshot> =
        weatherFieldRecords.take(limit)
    override suspend fun getRouteFieldRecordsForHistories(historyIds: List<String>, limit: Int): List<ConversationFieldRecordSnapshot> =
        routeFieldRecords.filter { it.historyId in historyIds }.take(limit)
    override suspend fun getAllAtomicClaims(): List<AtomicClaimEntity> = atomicClaims
    override suspend fun getTopicAssignments(): List<MemoryTopicAssignmentEntity> = emptyList()
    override suspend fun getProfileEntries(): List<ProfileEntryEntity> = profileEntries
    override suspend fun getRecentEpisodeSummaries(limit: Int): List<EpisodeSummaryEntity> = emptyList()
    override suspend fun getEpisodeSummaryForHistory(historyId: String): EpisodeSummaryEntity? = null
    override suspend fun getRecentContextLinks(limit: Int): List<MessageContextLinkEntity> = emptyList()
    override suspend fun updateConversationActiveHistory(conversationId: String,
        activeHistoryId: String?): Unit {}
    override suspend fun getMessages(conversationId: String): List<ChatMessageEntity> = messages.filter { it.conversationId == conversationId }
    override suspend fun getLatestConversationWithMessages(): ConversationEntity? = latest
}
