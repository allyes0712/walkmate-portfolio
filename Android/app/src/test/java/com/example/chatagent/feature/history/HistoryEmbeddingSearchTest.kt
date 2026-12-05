package com.example.chatagent.feature.history

import com.example.chatagent.feature.chat.retrieval.HistorySearchTextBuilder
import com.example.chatagent.feature.chat.retrieval.embedding.CosineSimilarity
import com.example.chatagent.feature.chat.retrieval.embedding.EmbeddingHistorySearch
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.temporal.DayPartLexicalResolver
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryEmbeddingSearchTest {
    @Test
    fun cosine_handlesNormalZeroAndMismatch() {
        assertEquals(1f, CosineSimilarity.score(floatArrayOf(1f, 0f), floatArrayOf(1f, 0f)), 0.0001f)
        assertEquals(0f, CosineSimilarity.score(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f)), 0.0001f)
        assertEquals(0f, CosineSimilarity.score(floatArrayOf(1f), floatArrayOf(1f, 2f)), 0.0001f)
    }

    @Test
    fun textBuilder_excludesBlankAndIncludesMultipleMedia() {
        val text = HistorySearchTextBuilder.build(HistoryItem(
            locationAddress = "봉천동 A",
            note = "야시장에 들렀다가 산책함",
            weather = "맑음",
            temperature = 25.6f,
            mediaArtist = "King Gnu",
            mediaTitle = "白日"
        ))
        assertTrue(text.whole.contains("장소: 봉천동 A"))
        assertTrue(text.whole.contains("야시장"))
        assertTrue(text.whole.contains("King Gnu"))
        assertTrue(text.media!!.contains("白日"))
    }

    @Test
    fun search_sumsMatchingFieldSimilaritiesWithoutLlm() = runBlocking {
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = when {
                text.contains("King") -> floatArrayOf(1f, 0f)
                else -> floatArrayOf(0f, 1f)
            }
        }
        val records = listOf(HistoryItem(id = "h1"), HistoryItem(id = "h2"))
        val results = EmbeddingHistorySearch(model).search(
            query = "King Gnu",
            records = records,
            storedEmbeddings = listOf(
                StoredHistoryEmbedding("h1", floatArrayOf(0f, 1f), null, null, null, floatArrayOf(1f, 0f), model.cacheKey),
                StoredHistoryEmbedding("h2", floatArrayOf(1f, 0f), null, null, null, floatArrayOf(0f, 1f), model.cacheKey)
            )
        )
        assertEquals("h1", results.first().historyId)
    }

    @Test
    fun temporalExtractor_keepsOnlyOriginalDateAndTimeEvidence() {
        val evidence = MinimalTemporalExtractor.extract("어제 저녁에 야시장에 갔어")
        assertEquals(listOf("어제"), evidence.dateEvidence)
        assertEquals(listOf("저녁"), evidence.timeEvidence)
        val lexical = DayPartLexicalResolver.preprocess(evidence)
        assertEquals(17, lexical.dayPart?.hourRange?.first)
    }
}
