package com.example.chatagent.feature.memory.application

/** Optional history filter supplied by a caller; never owns a live conversation. */
data class MemoryInspectionScope(
    val activeHistoryIds: List<String> = emptyList(),
    val candidateHistoryIds: List<String> = emptyList()
)
