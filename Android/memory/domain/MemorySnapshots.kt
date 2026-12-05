package com.example.chatagent.feature.memory.domain

import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.history.domain.HistoryItem
import org.json.JSONArray

data class MemoryQueueStats(
    val pending: Int = 0,
    val processing: Int = 0,
    val done: Int = 0,
    val failed: Int = 0,
    val pendingSummaries: Int = 0,
    val pendingTopicClassifications: Int = 0,
    val missedMediaFeedback: Int = 0,
    val failedSummaries: Int = 0,
    val pendingFieldBackfills: Int = 0
) {
    val pendingAtomicClaims: Int get() = (pending - pendingSummaries).coerceAtLeast(0)
    val failedAtomicClaims: Int get() = (failed - failedSummaries).coerceAtLeast(0)
}

data class MemoryTopicAssignmentSnapshot(
    val claimId: String,
    val l1Key: String,
    val l1Label: String,
    val l2Key: String,
    val l2Label: String
)

fun com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity.toSnapshot() =
    MemoryTopicAssignmentSnapshot(claimId, l1Key, l1Label, l2Key, l2Label)

data class ProfileEntrySnapshot(
    val id: String,
    val l1Label: String,
    val l2Label: String,
    val type: String,
    val subject: String,
    val statement: String,
    val status: String,
    val sourceClaimIds: List<String>,
    val latestSourceMessageAt: Long?,
    val nextReviewAt: Long?
)

fun com.example.chatagent.feature.memory.data.db.ProfileEntryEntity.toSnapshot(
    now: Long = System.currentTimeMillis()
) = ProfileEntrySnapshot(
    id, l1Label, l2Label, type, subject, statement,
    ProfilePostProcessor.status(this, now),
    sourceClaimIds.toStringList(), latestSourceMessageAt,
    ProfilePostProcessor.reviewAt(type, latestSourceMessageAt)
)

data class PendingExtractionSnapshot(
    val id: String,
    val conversationId: String,
    val sourceMessageId: String,
    val historyId: String?,
    val triggerReason: String,
    val status: String,
    val attemptCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val lastError: String?
)

fun com.example.chatagent.feature.memory.data.db.PendingExtractionEntity.toSnapshot() = PendingExtractionSnapshot(
    id = id,
    conversationId = conversationId,
    sourceMessageId = sourceMessageId,
    historyId = historyId,
    triggerReason = triggerReason,
    status = status,
    attemptCount = attemptCount,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastError = lastError
)

data class AtomicClaimSnapshot(
    val id: String,
    val sourceMessageId: String,
    val historyId: String?,
    val mediaId: String?,
    val expression: String,
    val reason: String,
    val topic: String,
    val historyFields: List<String>,
    val sentiment: String?,
    val createdAt: Long,
    val profileType: String = "none",
    val hasHistoryData: Boolean = false
)

/** Read projection: all tags of one stored fact share [id]. */
data class ConversationFieldRecordSnapshot(
    val id: String,
    val field: String,
    val sourceMessageId: String,
    val sourceMessageCreatedAt: Long,
    val historyId: String?,
    val entityKey: String?,
    val entityLabel: String?,
    val expression: String,
    val fieldValue: String,
    val sourceEvidence: String,
    val topic: String,
    val sentiment: String?,
    val createdAt: Long,
    val linkedHistoryTemperatureC: Float? = null,
    val linkedHistoryTarget: String? = null,
    val hasHistoryData: Boolean = false
)

fun com.example.chatagent.feature.memory.data.db.ConversationFieldValue.toSnapshot(
    id: String, field: String
) = ConversationFieldRecordSnapshot(
    id, field, sourceMessageId, sourceMessageCreatedAt, historyId, entityKey,
    entityLabel, expression, fieldValue, sourceEvidence, topic, sentiment, createdAt
)

/** Resolve the recorded temperature through the persisted History ID for inspector display. */
fun List<ConversationFieldRecordSnapshot>.withLinkedHistoryTargets(
    histories: List<HistoryItem>
): List<ConversationFieldRecordSnapshot> {
    val historiesById = histories.associateBy { it.id }
    return map { record ->
        val history = historiesById[record.historyId]
        val target = com.example.chatagent.feature.memory.profile.HistoryFieldTargetEvidence
            .label(record, history)
        record.copy(
            linkedHistoryTemperatureC = history?.temperature?.takeIf { record.field == "WEATHER" },
            linkedHistoryTarget = target,
            hasHistoryData = target != null
        )
    }
}

fun com.example.chatagent.feature.memory.data.db.AtomicClaimEntity.toSnapshot() = AtomicClaimSnapshot(
    id = id,
    sourceMessageId = sourceMessageId,
    historyId = historyId,
    mediaId = mediaId,
    expression = expression,
    reason = reason,
    topic = topic,
    historyFields = historyFields.toStringList(),
    sentiment = sentiment,
    createdAt = createdAt,
    profileType = profileType
)

private fun String.toStringList(): List<String> = runCatching {
    val values = JSONArray(this)
    buildList {
        for (index in 0 until values.length()) values.optString(index).takeIf { it.isNotBlank() }?.let(::add)
    }
}.getOrDefault(emptyList())

data class EpisodeSummarySnapshot(
    val id: String,
    val historyId: String,
    val summary: String,
    val sourceClaimIds: String,
    val createdAt: Long,
    val updatedAt: Long
)

fun com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity.toSnapshot() = EpisodeSummarySnapshot(
    id = id,
    historyId = historyId,
    summary = summary,
    sourceClaimIds = sourceClaimIds,
    createdAt = createdAt,
    updatedAt = updatedAt
)

data class MessageContextLinkSnapshot(
    val id: String,
    val messageId: String,
    val historyId: String?,
    val linkType: String,
    val confidence: Float,
    val createdAt: Long
)

fun com.example.chatagent.feature.chat.data.db.MessageContextLinkEntity.toSnapshot() = MessageContextLinkSnapshot(
    id = id,
    messageId = messageId,
    historyId = historyId,
    linkType = linkType,
    confidence = confidence,
    createdAt = createdAt
)
