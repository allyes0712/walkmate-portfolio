package com.example.chatagent.feature.chat

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.music.MediaCanonicalizer
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.retrieval.RelevantMemoryRetriever
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.HistoryFocusStatus
import com.example.chatagent.platform.database.conversation.AiMemoryDatabase
import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.chat.prompt.HistoryPromptContextBuilder
import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RelevantMemoryInstrumentedTest {

    @Test
    fun mr1Mr2AndTopicMediaRetrieval_areScopedDeduplicatedAndInjected() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val repository = AiMemoryRepository.getInstance(context)
        val suffix = UUID.randomUUID().toString()
        val sourcePrefix = "relevant-memory-$suffix"
        val h1 = "test-H1-$suffix"
        val h5 = "test-H5-$suffix"
        val wonderwallMediaId = MediaCanonicalizer.id("Wonderwall", "Oasis")!!
        val hakujitsuMediaId = MediaCanonicalizer.id("白日", "King Gnu")!!
        val rememberedValue = "Wonderwall이 당시 흐린 날씨와 잘 어울렸음"

        try {
            saveClaim(repository, "$sourcePrefix-h5-a", h5, wonderwallMediaId, rememberedValue)
            saveClaim(repository, "$sourcePrefix-h5-b", h5, wonderwallMediaId, rememberedValue)
            saveClaim(
                repository,
                "$sourcePrefix-h1",
                h1,
                hakujitsuMediaId,
                "白日이 맑은 날씨와 잘 어울렸음"
            )
            repository.saveEpisodeSummary(h5, "흐린 성수 산책에서 Wonderwall을 좋게 평가했다.", emptyList())
            repository.saveEpisodeSummary(h1, "봉천동 산책에서 白日을 들었다.", emptyList())

            val activeH5 = RelevantMemoryRetriever.retrieve(
                repository = repository,
                activeHistoryId = h5,
                mediaIds = listOf(wonderwallMediaId, hakujitsuMediaId)
            )
            assertEquals(1, activeH5.claims.size)
            assertTrue(activeH5.claims.all { it.historyId == h5 })
            assertEquals(h5, activeH5.summaries.single().historyId)

            val history = HistoryItem(
                id = h5,
                locationAddress = "성수동",
                mediaTitle = "Wonderwall",
                mediaArtist = "Oasis",
                isWalkRecord = true
            )
            val prompt = HistoryPromptContextBuilder.build(
                records = listOf(history),
                query = "성수에서 걸었던 날 얘기 다시 해보자.",
                conversationContext = ConversationContext(
                    activeHistoryIds = listOf(h5),
                    focusStatus = HistoryFocusStatus.CONFIRMED
                ),
                relevantClaims = activeH5.claims,
                relevantSummaries = activeH5.summaries
            )
            assertNotNull(prompt)
            assertTrue(prompt!!.contains("[RELEVANT MEMORY]"))
            assertEquals(1, Regex(Regex.escape(rememberedValue)).findAll(prompt).count())
            assertTrue(prompt.contains("흐린 성수 산책에서 Wonderwall을 좋게 평가했다."))
            assertFalse(prompt.contains("白日이 맑은 날씨와 잘 어울렸음"))

            val activeH1 = RelevantMemoryRetriever.retrieve(
                repository = repository,
                activeHistoryId = h1,
                mediaIds = listOf(wonderwallMediaId)
            )
            assertTrue(activeH1.claims.all { it.historyId == h1 })
            assertFalse(activeH1.claims.any { it.expression == rememberedValue })

            val mediaMemory = RelevantMemoryRetriever.retrieve(
                repository = repository,
                activeHistoryId = null,
                mediaIds = listOf(wonderwallMediaId)
            )
            assertTrue(mediaMemory.claims.isNotEmpty())
            assertTrue(mediaMemory.claims.all { it.historyId == h5 })
        } finally {
            withContext(Dispatchers.IO) {
                val db = AiMemoryDatabase.getInstance(context).openHelper.writableDatabase
                db.execSQL("DELETE FROM atomic_claims WHERE sourceMessageId LIKE ?", arrayOf("$sourcePrefix%"))
                db.execSQL("DELETE FROM episode_summaries WHERE historyId IN (?, ?)", arrayOf(h1, h5))
            }
        }
    }

    private suspend fun saveClaim(
        repository: AiMemoryRepository,
        sourceMessageId: String,
        historyId: String,
        mediaId: String,
        value: String
    ) {
        repository.saveAtomicClaims(
            sourceMessageId = sourceMessageId,
            fallbackHistoryId = historyId,
            fallbackMediaId = mediaId,
            claims = listOf(
                ExtractedAtomicClaim(
                    expression = value,
                    reason = "사용자가 음악에 대한 평가를 직접 말함",
                    topic = "음악 평가",
                    historyFields = listOf("MEDIA"),
                    sentiment = "positive",
                    historyId = historyId,
                    mediaId = mediaId
                )
            )
        )
    }
}
