package com.example.chatagent.feature.chat.retrieval.embedding

import com.example.chatagent.feature.chat.retrieval.SearchDebugLogger
import com.example.chatagent.feature.history.domain.HistoryItem

data class HistorySemanticSearchResult(
    val historyId: String,
    val score: Float,
    val wholeScore: Float,
    val locationScore: Float?,
    val noteScore: Float?,
    val weatherScore: Float?,
    val mediaScore: Float?
)

data class StoredHistoryEmbedding(
    val historyId: String,
    val wholeEmbedding: FloatArray,
    val locationEmbedding: FloatArray?,
    val noteEmbedding: FloatArray?,
    val weatherEmbedding: FloatArray?,
    val mediaEmbedding: FloatArray?,
    val modelKey: String? = null
)

/** History 수가 많지 않은 동안 사용하는 brute-force semantic baseline. */
class EmbeddingHistorySearch(
    private val model: TextEmbeddingModel
) {
    suspend fun search(
        query: String,
        records: List<HistoryItem>,
        storedEmbeddings: List<StoredHistoryEmbedding>,
        topK: Int = 5
    ): List<HistorySemanticSearchResult> {
        if (query.isBlank() || records.isEmpty()) return emptyList()
        SearchDebugLogger.d("initial records=${records.size}")
        SearchDebugLogger.d("embedding query=$query")
        val queryVector = model.embedQuery(query)
        val recordById = records.associateBy { it.id }
        val embeddingCandidates = storedEmbeddings.count { it.historyId in recordById }
        SearchDebugLogger.d("embedding corpus=$embeddingCandidates")
        val results = storedEmbeddings.mapNotNull { stored ->
            if (stored.historyId !in recordById || stored.modelKey != model.cacheKey) return@mapNotNull null
            val whole = CosineSimilarity.score(queryVector, stored.wholeEmbedding)
            val location = stored.locationEmbedding?.let { CosineSimilarity.score(queryVector, it) }
            val note = stored.noteEmbedding?.let { CosineSimilarity.score(queryVector, it) }
            val weather = stored.weatherEmbedding?.let { CosineSimilarity.score(queryVector, it) }
            val media = stored.mediaEmbedding?.let { CosineSimilarity.score(queryVector, it) }
            // 여러 field가 동시에 query와 맞을수록 높은 점수를 주기 위해
            // field similarity를 모두 합산한다. 빈 field는 제외한다.
            val fieldSum = listOfNotNull(location, note, weather, media).sum()
            HistorySemanticSearchResult(
                stored.historyId,
                0.5f * whole + 0.5f * fieldSum,
                whole,
                location,
                note,
                weather,
                media
            )
        }.sortedByDescending { it.score }.take(topK.coerceAtLeast(0))
        SearchDebugLogger.d("embedding results=${results.size}")
        return results
    }
}
