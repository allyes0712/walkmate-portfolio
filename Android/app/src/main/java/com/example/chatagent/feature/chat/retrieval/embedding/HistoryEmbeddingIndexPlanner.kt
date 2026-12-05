package com.example.chatagent.feature.chat.retrieval.embedding

import com.example.chatagent.feature.chat.retrieval.HistorySearchTextBuilder
import com.example.chatagent.feature.history.domain.HistoryItem

/** 현재 모델/기록에 필요한 벡터가 없는 History만 골라 증분 생성한다. */
internal object HistoryEmbeddingIndexPlanner {
    fun missing(
        records: List<HistoryItem>,
        storedEmbeddings: List<StoredHistoryEmbedding>,
        modelKey: String
    ): List<HistoryItem> {
        val indexed = storedEmbeddings.filter { it.modelKey == modelKey }.associateBy { it.historyId }
        return records.filter { record ->
            val text = HistorySearchTextBuilder.build(record)
            if (text.whole.isBlank()) return@filter false
            val stored = indexed[record.id]
            stored == null || stored.wholeEmbedding.isEmpty() ||
                (text.location != null && stored.locationEmbedding?.isNotEmpty() != true) ||
                (text.note != null && stored.noteEmbedding?.isNotEmpty() != true) ||
                (text.weather != null && stored.weatherEmbedding?.isNotEmpty() != true) ||
                (text.media != null && stored.mediaEmbedding?.isNotEmpty() != true)
        }
    }
}
