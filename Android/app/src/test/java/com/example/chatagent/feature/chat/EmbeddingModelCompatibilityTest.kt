package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.*
import com.example.chatagent.feature.chat.retrieval.embedding.EmbeddingHistorySearch
import com.example.chatagent.feature.chat.retrieval.embedding.LlamaTextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.ai.runtime.EmbeddingEngine
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EmbeddingModelCompatibilityTest {
    private val model = object : TextEmbeddingModel {
        override val cacheKey = "new-embeddinggemma-model"
        override suspend fun embed(text: String): FloatArray = error("Queries must use embedQuery")
        override suspend fun embedQuery(text: String) = floatArrayOf(1f, 0f)
    }
    private val record = HistoryItem(id = "history", note = "비 오는 날 카페")
    private fun stored(key: String?) = StoredHistoryEmbedding(record.id, floatArrayOf(1f, 0f), null,
        floatArrayOf(1f, 0f), null, null, key)

    @Test fun semanticSearchRejectsDifferentModelAndUnstampedVectorsEvenWithSameDimension() = runBlocking {
        for (key in listOf(null, "old-gguf-model")) {
            assertTrue(EmbeddingHistorySearch(model).search("질문", listOf(record), listOf(stored(key))).isEmpty())
        }
        assertEquals(1, EmbeddingHistorySearch(model).search("질문", listOf(record), listOf(stored(model.cacheKey))).size)
    }

    @Test fun hybridSearchKeepsLexicalEvidenceButDoesNotCompareStaleVectors() = runBlocking {
        val result = HybridHistoryCandidateScorer(model).score("카페", ExtractedSearchQuery(
            conditions = listOf(QueryCondition("NOTE", "카페", "카페"))),
            records = listOf(record), storedEmbeddings = listOf(stored("old-model"))).single()
        assertNull(result.wholeScore)
        assertTrue(result.fieldScores.isEmpty())
        assertTrue(result.conditionScores.isEmpty())
        assertEquals(1f, result.lexicalScore, 0f)
    }

    @Test fun adapterPreservesQueryAndDocumentRoles() = runBlocking {
        val engine = object : EmbeddingEngine {
            override val modelIdentity = "embeddinggemma"
            override suspend fun loadModel(file: File, contextLength: Int) = Result.success(Unit)
            override suspend fun embed(text: String): Result<FloatArray> = error("Unspecified role")
            override suspend fun embedQuery(text: String) = Result.success(floatArrayOf(1f))
            override suspend fun embedDocument(text: String) = Result.success(floatArrayOf(2f))
            override suspend fun unload() = Unit
            override fun isLoaded(file: File?) = true
        }
        val adapter = LlamaTextEmbeddingModel(engine)
        assertEquals("embeddinggemma", adapter.cacheKey)
        assertArrayEquals(floatArrayOf(1f), adapter.embedQuery("질문"), 0f)
        assertArrayEquals(floatArrayOf(2f), adapter.embedDocument("기록"), 0f)
    }
}
