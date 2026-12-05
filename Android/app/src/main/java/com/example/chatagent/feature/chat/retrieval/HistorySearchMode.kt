package com.example.chatagent.feature.chat.retrieval

/** 검색 경로를 비교/전환하기 위한 최소 모드 집합. */
enum class HistorySearchMode {
    QEXTRACTOR_TEMPORAL_HYBRID,
    TOOL_AGENT,
    TOOL_AGENT_LOOP,
    CONTEXT_AGENT,
    TEMPORAL_EMBEDDING,
    EMBEDDING_ONLY
}

data class HistorySearchResult(
    val historyId: String,
    val score: Float? = null,
    val wholeScore: Float? = null,
    val locationScore: Float? = null,
    val noteScore: Float? = null,
    val weatherScore: Float? = null,
    val mediaScore: Float? = null
)
