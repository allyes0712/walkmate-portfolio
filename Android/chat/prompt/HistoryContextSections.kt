package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import com.example.chatagent.feature.chat.prompt.HistoryContextData.appendRecordYaml
import com.example.chatagent.feature.chat.prompt.HistoryContextData.clean
import com.example.chatagent.feature.chat.prompt.HistoryContextData.formatDecimal
import com.example.chatagent.feature.chat.prompt.HistoryContextData.formatTracks
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Serializes bounded data sections; model instructions live in HistoryContextPolicy. */
internal object HistoryContextSections {
    fun StringBuilder.appendRelevantMemory(
        claims: List<AtomicClaimEntity>,
        summaries: List<EpisodeSummaryEntity>
    ) {
        if (claims.isEmpty() && summaries.isEmpty()) return
        appendLine("[RELEVANT MEMORY]")
        summaries.distinctBy { it.historyId }.take(3).forEach { summary ->
            appendLine("episode_history_id: ${clean(summary.historyId)}")
            appendLine("summary: ${clean(summary.summary)}")
        }
        claims
            .distinctBy { claim ->
                Triple(
                    claim.historyId,
                    claim.topic,
                    claim.expression.lowercase(Locale.KOREA).replace(Regex("\\s+"), " ").trim()
                )
            }
            .sortedByDescending { it.createdAt }
            .take(8)
            .forEach { claim ->
                appendLine("claim_history_id: ${clean(claim.historyId ?: "-")}")
                appendLine("memory_topic: ${clean(claim.topic)}")
                appendLine("memory: ${clean(claim.expression)}")
                appendLine("reason: ${clean(claim.reason)}")
                appendLine("history_fields: ${clean(claim.historyFields)}")
                claim.sentiment?.takeIf { it.isNotBlank() }?.let {
                    appendLine("sentiment: ${clean(it)}")
                }
            }
        appendLine(HistoryContextPolicy.MEMORY)
        appendLine()
    }

    fun StringBuilder.appendActiveHistory(
        item: HistoryItem?,
        dateFormat: SimpleDateFormat
    ) {
        appendLine("[ACTIVE HISTORY]")
        if (item == null) {
            appendLine("-")
            return
        }
        appendRecordYaml(item, dateFormat)
        appendLine(HistoryContextPolicy.ACTIVE_HISTORY)
        appendLine()
    }

    fun StringBuilder.appendUserConfirmedSelection(
        item: HistoryItem,
        query: String,
        dateFormat: SimpleDateFormat
    ) {
        appendLine(HistoryContextPolicy.confirmedSelection(
            historyId = clean(item.id),
            query = clean(query),
            time = dateFormat.format(Date(item.timestamp))
        ))
        appendLine()
    }

    fun StringBuilder.appendCandidateHistories(
        items: List<HistoryItem>,
        dateFormat: SimpleDateFormat
    ) {
        appendLine("[CANDIDATE HISTORIES]")
        if (items.isEmpty()) {
            appendLine("-")
            return
        }
        items.take(3).forEachIndexed { index, item ->
            appendLine("${index + 1}.")
            appendRecordYaml(item, dateFormat, indent = "")
        }
        appendLine()
    }

    fun StringBuilder.appendUnresolvedCandidatePolicy() {
        appendLine(HistoryContextPolicy.UNRESOLVED_CANDIDATES)
        appendLine()
    }

    fun StringBuilder.appendConversationState(conversationContext: ConversationContext?) {
        appendLine("[CONVERSATION STATE]")
        appendLine("recent_clues:")
        val clues = conversationContext?.recentKeywords.orEmpty()
        if (clues.isEmpty()) appendLine("- 없음") else clues.take(8).forEach { appendLine("- $it") }
        appendLine()
    }

    fun StringBuilder.appendResponseRules(
        activeRecords: List<HistoryItem>,
        candidateRecords: List<HistoryItem>
    ) {
        appendLine("[RESPONSE RULES]")
        if (activeRecords.isNotEmpty()) appendLine(HistoryContextPolicy.RESPONSE_ACTIVE)
        appendLine(HistoryContextPolicy.RESPONSE_BASE)
        if (activeRecords.any { formatTracks(it, 1).isNotBlank() } &&
            (activeRecords + candidateRecords).any { it.weatherSummary.isNotBlank() }
        ) {
            appendLine(HistoryContextPolicy.RESPONSE_MUSIC_WEATHER)
        }
        if (candidateRecords.isNotEmpty() && activeRecords.isEmpty()) {
            appendLine(HistoryContextPolicy.RESPONSE_CANDIDATES)
        }
        appendLine(HistoryContextPolicy.RESPONSE_LENGTH)
        appendLine()
    }

    fun StringBuilder.appendSummary(summaryRecords: List<HistoryItem>, dateFormat: SimpleDateFormat) {
        val summarySorted = summaryRecords.sortedByDescending { it.timestamp }
        val walkRecords = summaryRecords.filter { it.isWalkRecord }
        val firstDate = summarySorted.lastOrNull()?.let { dateFormat.format(Date(it.timestamp)) }
        val lastDate = summarySorted.firstOrNull()?.let { dateFormat.format(Date(it.timestamp)) }

        appendLine("[HISTORY SUMMARY]")
        appendLine("전체 기록: ${summaryRecords.size}개")
        if (firstDate != null && lastDate != null) appendLine("기간: $firstDate ~ $lastDate")
        if (walkRecords.isNotEmpty()) {
            val totalDistanceKm = walkRecords.sumOf { it.walkDistanceMeters.toDouble() } / 1_000.0
            val totalMinutes = walkRecords.sumOf { it.walkDurationSeconds } / 60
            appendLine("산책: ${walkRecords.size}회")
            appendLine("총 거리: ${formatDecimal(totalDistanceKm)}km")
            appendLine("총 시간: ${totalMinutes}분")
        }
    }
}
