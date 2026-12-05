package com.example.chatagent.feature.chat

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.LightweightContextUpdater
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.memory.extraction.QwenAtomicClaimExtractor
import com.example.chatagent.feature.chat.prompt.HistoryPromptContextBuilder
import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractor
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiMemoryCoreInstrumentedTest {

    @Test
    fun q3_preservesSourceDateAndTimeEvidence() {
        val result = QueryExtractor.validatedTemporalEvidence(
            ExtractedSearchQuery(dateEvidence = listOf("어제", "지난주"), timeEvidence = listOf("저녁")),
            "어제 저녁에 산책하면서 들은 노래가 날씨랑 잘 어울리더라."
        )
        assertEquals(listOf("어제"), result.dateEvidence)
        assertEquals(listOf("저녁"), result.timeEvidence)
    }

    @Test
    fun r2AndR3_keepArtistMatchesAsCandidatesThenNarrowByDuration() {
        val h1 = history("H1", 2_000L, 11)
        val h2 = history("H2", 1_000L, 4)

        val r2 = LightweightContextUpdater.update("King Gnu 들었던 기록", listOf(h1, h2))
        assertTrue(r2.context.activeHistoryIds.isEmpty())
        assertEquals(listOf("H1", "H2"), r2.context.candidateHistoryIds)

        val r3 = LightweightContextUpdater.update(
            "11분 정도 걸었던 거",
            listOf(h1, h2),
            previous = ConversationContext(
                candidateHistoryIds = r2.context.candidateHistoryIds,
                focusStatus = r2.context.focusStatus
            )
        )
        assertEquals(listOf("H1"), r3.context.activeHistoryIds)
        assertTrue(r3.context.candidateHistoryIds.isEmpty())
    }

    @Test
    fun prompt_injectsCurrentUserExactlyOnce() {
        val current = "그 노래 좋았어."
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = current,
            history = listOf(
                ChatMessage(id = "old", text = "이전 대화", isUser = true),
                ChatMessage(id = "current", text = current, isUser = true),
                ChatMessage(id = "placeholder", text = "답변 생각 중…", isUser = false)
            ),
            modelName = "google_gemma.gguf",
            excludedHistoryMessageIds = setOf("current", "placeholder")
        )

        assertEquals(1, Regex(Regex.escape(current)).findAll(prompt).count())
        assertFalse(prompt.contains("답변 생각 중…"))
    }

    @Test
    fun extraction_usesOnlyTheStructuredMemoryContract() {
        val target = "좀 답답해서 나왔는데 걷고 나니까 괜찮아졌어."
        val prompt = QwenAtomicClaimExtractor.buildPrompt(
            ChatMessageEntity("source", "conversation", "user", target, 1L)
        )
        assertEquals(1, Regex(Regex.escape(target)).findAll(prompt).count())
        assertFalse(prompt.contains("최근 대화:"))
        assertFalse(prompt.contains("\"claims\""))

        val parsed = QwenAtomicClaimExtractor.parse(
            """{"memories":[{"expression":"걷고 나니 괜찮아졌다","reason":"사용자가 상태 변화를 직접 말했다","topic":"산책 후 상태","historyFields":["WALK"],"sentiment":"positive"}]}""",
            "H1"
        )
        assertEquals("걷고 나니 괜찮아졌다", parsed.claims.single().expression)
        assertEquals(listOf("WALK"), parsed.claims.single().historyFields)
    }

    @Test
    fun g1AndG4_contextMakesRawEvidenceAndRelationBoundaryExplicit() {
        val h1 = HistoryItem(
            id = "H1",
            timestamp = 2_000L,
            weather = "맑음",
            temperature = 25.6f,
            note = "막연한 메모",
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
        )
        val context = HistoryPromptContextBuilder.build(
            records = listOf(h1),
            query = "어제 들었던 노래 날씨랑 잘 맞더라.",
            conversationContext = ConversationContext(activeHistoryIds = listOf("H1"))
        )!!

        assertTrue(context.contains("title: 白日"))
        assertTrue(context.contains("condition: 맑음"))
        assertTrue(context.contains("어떤 노래였는지 다시 묻지 말고"))
        val fullPrompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "음악이 잘 어울렸어.",
            historyContext = context,
            modelName = "google_gemma.gguf"
        )
        assertTrue(fullPrompt.contains("음악과 날씨가 잘 어울렸다는 평가는 음악이 기분을 좋게 했다는 뜻이 아닙니다"))
    }

    private fun history(id: String, timestamp: Long, durationMinutes: Int) = HistoryItem(
        id = id,
        timestamp = timestamp,
        isWalkRecord = true,
        walkDurationSeconds = durationMinutes * 60L,
        playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
    )
}
