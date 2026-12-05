package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.embedding.HistoryEmbeddingIndexPlanner
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryEmbeddingIndexPlannerTest {
    @Test fun newChangedModelAndMissingFieldVectorsAreRebuilt() {
        val complete = HistoryItem(id = "complete", note = "야시장 방문")
        val missingField = HistoryItem(id = "weather", note = "산책", weather = "맑음")
        val newRecord = HistoryItem(id = "new", locationAddress = "성수동")
        val oldModel = HistoryItem(id = "old-model", note = "고양이")
        val emptyRecord = HistoryItem(id = "empty")
        val vector = floatArrayOf(1f, 0f)
        val stored = listOf(
            StoredHistoryEmbedding("complete", vector, null, vector, null, null, "current"),
            StoredHistoryEmbedding("weather", vector, null, vector, null, null, "current"),
            StoredHistoryEmbedding("old-model", vector, null, vector, null, null, "previous")
        )

        val missing = HistoryEmbeddingIndexPlanner.missing(
            listOf(complete, missingField, newRecord, oldModel, emptyRecord), stored, "current"
        )

        assertEquals(listOf("weather", "new", "old-model"), missing.map { it.id })
    }
}
