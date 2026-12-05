package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.EpisodeSummaryEntity
import com.example.chatagent.feature.chat.prompt.HistoryContextData.appendRecordYaml
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * History 데이터를 작은 로컬 모델이 읽기 쉬운 텍스트 컨텍스트로 변환한다.
 * 사진 경로, 테마 JSON, 전체 GPS 경로처럼 답변에 불필요한 원본 데이터는 포함하지 않는다.
 */
object HistoryPromptContextBuilder {
    // llama.cpp 엔진의 2,048-token context 안에서 대화와 답변 공간을 남긴다.
    // 2,048-token 모델에서 system policy/current turn/답변 공간을 남긴다.
    // 3,600자는 실제 기기에서 입력 2,028 token까지 차 답변이 20 token에 잘렸다.
    private const val MAX_CONTEXT_CHARS = 2_400

    fun build(
        records: List<HistoryItem>,
        query: String,
        conversationContext: ConversationContext? = null,
        summaryRecords: List<HistoryItem> = records,
        interpretationHint: String? = null,
        relevantClaims: List<AtomicClaimEntity> = emptyList(),
        relevantSummaries: List<EpisodeSummaryEntity> = emptyList(),
        currentLocation: String? = null,
        userConfirmedHistorySelection: Boolean = false,
        includeGlobalFallback: Boolean = true,
        extractedFields: Set<String>? = null
    ): String? {
        if (records.isEmpty()) return null

        val (activeRecords, candidateRecords, selected) = HistoryContextData.select(records, query, conversationContext)
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)
        if (extractedFields != null) {
            if (extractedFields.isEmpty()) return null
            // Ordinary conversation only includes explicitly requested structured fields.
            // Facts themselves already arrive through graph retrieval; do not repeat summaries or memories.
            val scoped = (activeRecords + candidateRecords).distinctBy { it.id }.take(3)
            val details = scoped.mapNotNull { record ->
                buildString { appendRecordYaml(record, dateFormat, fields = extractedFields) }
                    .trim().takeIf { it.isNotBlank() }
            }
            return details.takeIf { it.isNotEmpty() }?.joinToString("\n\n", prefix = "[기록 정보]\n")
                ?.take(MAX_CONTEXT_CHARS)
        }
        return with(HistoryContextSections) {
            buildString {
                if (includeGlobalFallback || activeRecords.isNotEmpty() || candidateRecords.isNotEmpty()) {
                    appendSummary(summaryRecords, dateFormat)
                }
                if ((includeGlobalFallback || activeRecords.isNotEmpty()) && !currentLocation.isNullOrBlank()) {
                    appendLine(HistoryContextPolicy.currentLocation(currentLocation))
                    appendLine()
                }
                appendLine()
                appendActiveHistory(activeRecords.firstOrNull(), dateFormat)
                if (userConfirmedHistorySelection && activeRecords.isNotEmpty()) {
                    appendUserConfirmedSelection(activeRecords.first(), query, dateFormat)
                }
                if (candidateRecords.isNotEmpty() && activeRecords.isEmpty()) {
                    appendUnresolvedCandidatePolicy()
                }
                // 길이 제한에 걸리더라도 확정된 episode의 memory가 후보/최근 기록보다 먼저 남게 한다.
                appendRelevantMemory(relevantClaims, relevantSummaries)
                appendCandidateHistories(candidateRecords, dateFormat)
                if (includeGlobalFallback && activeRecords.isEmpty() && candidateRecords.isEmpty()) {
                    appendLine("[RELATED HISTORIES]")
                    selected.take(3).forEachIndexed { index, item ->
                        appendLine("${index + 1}.")
                        appendRecordYaml(item, dateFormat)
                    }
                    appendLine()
                }
                appendConversationState(conversationContext)
                if (!interpretationHint.isNullOrBlank()) {
                    appendLine(HistoryContextPolicy.interpretationHint(interpretationHint))
                    appendLine()
                }
                appendResponseRules(activeRecords, candidateRecords)
            }.trim().take(MAX_CONTEXT_CHARS)
        }
    }
}
