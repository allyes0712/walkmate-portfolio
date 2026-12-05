package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.capability.ai.prompt.PromptRepository

import com.example.chatagent.feature.chat.retrieval.HistoryRequestType

/** QExtractor request type에 맞는 최종 응답 생성 정책을 선택한다. */
object HistoryResponsePromptBuilder {
    fun build(type: HistoryRequestType?, userQuery: String, multipleFieldRecords: Boolean = false): String? = when (type) {
        HistoryRequestType.RETRIEVE ->
            PromptRepository.render(
                if (multipleFieldRecords) "conversation/history_response_multi_field"
                else "conversation/history_response_retrieve",
                mapOf("USER_QUERY" to userQuery)
            )
        HistoryRequestType.CONVERSATION ->
            PromptRepository.render("conversation/history_response_conversation", mapOf("USER_QUERY" to userQuery))
        HistoryRequestType.SUMMARIZE ->
            PromptRepository.render("conversation/history_response_summarize", mapOf("USER_QUERY" to userQuery))
        // EXISTS/AGGREGATE는 HistoryRequestExecutor가 결정적으로 계산해 직접 반환한다.
        HistoryRequestType.EXISTS,
        HistoryRequestType.RECOMMEND,
        HistoryRequestType.AGGREGATE,
        null -> null
    }

    fun evidenceSection(type: HistoryRequestType?, evidence: String): String = when (type) {
        HistoryRequestType.SUMMARIZE -> "[SUMMARY INPUT]\n$evidence"
        else -> "[MATCHED SEARCH EVIDENCE]\n$evidence\n후보에 없는 기록이나 사실은 선택하지 마세요."
    }
}
