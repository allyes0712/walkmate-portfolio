package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.memory.extraction.QwenAtomicClaimExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenAtomicClaimExtractorTest {
    @Test
    fun buildPrompt_usesGemma4TurnsForGemma4ExtractionModel() {
        val prompt = QwenAtomicClaimExtractor.buildPrompt(
            sourceMessage = ChatMessageEntity("message-1", "conversation-1", "user", "오늘 추웠어", 1L),
            modelName = "gemma-4-E2B-it-Q4_K_M.gguf"
        )

        // Gemma 4는 시스템·사용자 턴을 따로 받고, Gemma 3과 다른 토큰으로 생성을 시작한다.
        assertTrue(prompt.startsWith("<|turn>system\n"))
        assertTrue(prompt.contains("<turn|>\n<|turn>user\n"))
        assertTrue(prompt.endsWith("<turn|>\n<|turn>model\n"))
        assertFalse(prompt.contains("<|im_start|>"))
        assertFalse(prompt.contains("/no_think"))
        assertTrue(prompt.contains("오늘 추웠어"))
    }

    @Test
    fun buildPrompt_keepsOlderGemmaTurnsForGemma3ExtractionModel() {
        val prompt = QwenAtomicClaimExtractor.buildPrompt(
            sourceMessage = ChatMessageEntity("message-1", "conversation-1", "user", "오늘 추웠어", 1L),
            modelName = "gemma-3-1b-it.gguf"
        )
        assertTrue(prompt.startsWith("<bos><start_of_turn>user\n"))
        assertTrue(prompt.endsWith("<end_of_turn>\n<start_of_turn>model\n"))
    }

    @Test
    fun buildPrompt_keepsQwenJsonGenerationPrefixForQwenModel() {
        val prompt = QwenAtomicClaimExtractor.buildPrompt(
            sourceMessage = ChatMessageEntity("message-1", "conversation-1", "user", "오늘 추웠어", 1L),
            modelName = "Qwen3-1.7B-Q4_K_M.gguf"
        )

        assertTrue(prompt.startsWith("<|im_start|>system\n"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n\n</think>\n"))
        assertTrue(prompt.contains("/no_think"))
    }

    @Test
    fun buildPrompt_usesTheMemorySchemaAndIncludesSourceOnce() {
        val target = "좀 답답해서 나왔는데 걷고 나니까 괜찮아졌어."
        val history = "장소=한강공원"
        val prompt = QwenAtomicClaimExtractor.buildPrompt(
            sourceMessage = ChatMessageEntity("message-1", "conversation-1", "user", target, 1L),
            historyContext = history
        )

        assertEquals(1, Regex(Regex.escape(target)).findAll(prompt).count())
        assertEquals(1, Regex(Regex.escape(history)).findAll(prompt).count())
        assertTrue(prompt.contains("\"memories\""))
        assertTrue(prompt.contains("\"historyFields\": []"))
        assertTrue(prompt.contains("positive | negative | neutral"))
        assertTrue(Regex("\"profile_type\"\\s*:\\s*\"(current|preference|none)\"").containsMatchIn(prompt))
        assertFalse(prompt.contains("\"claims\""))
        assertFalse(prompt.contains("episodeSummary"))
    }

    @Test
    fun parse_extractsValidMemoriesAndUsesOnlyTrustedRoutingIds() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """
                ```json
                {
                  "memories": [{
                    "expression": "산책 뒤 답답함이 줄었다",
                    "reason": "사용자가 산책 후의 상태 변화를 직접 말했다",
                    "topic": "산책 후 기분 변화",
                    "historyFields": ["WALK", "ROUTE", "UNKNOWN", "WALK"],
                    "fieldValues": {"WALK":"걷기 쉬움", "UNKNOWN":"무시"},
                    "sentiment": "positive",
                    "profile_type": "current",
                    "historyId": "hallucinated-history"
                  }]
                }
                ```
            """.trimIndent(),
            fallbackHistoryId = "history-1"
        )

        val memory = result.claims.single()
        assertEquals("산책 뒤 답답함이 줄었다", memory.expression)
        assertEquals("사용자가 산책 후의 상태 변화를 직접 말했다", memory.reason)
        assertEquals("산책 후 기분 변화", memory.topic)
        assertEquals(listOf("WALK", "ROUTE"), memory.historyFields)
        assertEquals(mapOf("WALK" to "걷기 쉬움"), memory.fieldValues)
        assertEquals("positive", memory.sentiment)
        assertEquals("current", memory.profileType)
        assertEquals("history-1", memory.historyId)
    }

    @Test
    fun parse_rejectsIncompleteItemsAndNormalizesInvalidSentiment() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """
                {
                  "memories": [
                    {"expression":"이유 없음","reason":"","topic":"상태","historyFields":[],"sentiment":"negative"},
                    {"expression":"비가 왔다","reason":"사용자가 비가 왔다고 말했다","topic":"날씨","historyFields":["WEATHER"],"sentiment":"mixed","profile_type":"invented"}
                  ]
                }
            """.trimIndent(),
            fallbackHistoryId = null
        )

        assertEquals(1, result.claims.size)
        assertEquals("neutral", result.claims.single().sentiment)
        assertEquals("none", result.claims.single().profileType)
        assertEquals(listOf("WEATHER"), result.claims.single().historyFields)
    }

    @Test
    fun parse_acceptsAnEmptyMemoryArray() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """{"memories":[]}""",
            fallbackHistoryId = null
        )

        assertTrue(result.claims.isEmpty())
    }

    @Test
    fun parse_keepsExplicitPreference() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """{"memories":[{"expression":"재즈를 좋아한다","reason":"재즈를 좋아해","topic":"재즈","historyFields":["MEDIA"],"sentiment":"positive","profile_type":"preference"}]}""",
            fallbackHistoryId = null
        )
        assertEquals("preference", result.claims.single().profileType)
    }

    @Test
    fun parse_recoversExplicitPreferenceWhenModelSaysNone() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """{"memories":[{"expression":"좋아하는 소시지와 치즈를 샀다.","reason":"내가 좋아하는 소시지랑 치즈 사옴","topic":"식료품","historyFields":[],"profile_type":"none"}]}""",
            fallbackHistoryId = null
        )
        assertEquals("preference", result.claims.single().profileType)
    }

    @Test
    fun parse_recoversExplicitCurrentWhenModelSaysNone() {
        val result = QwenAtomicClaimExtractor.parse(
            rawText = """{"memories":[{"expression":"요즘 몸이 안 좋아서 산책이 힘들다.","reason":"요즘 몸이 안좋아서 산책이 힘드네","topic":"산책","historyFields":["WALK"],"profile_type":"none"}]}""",
            fallbackHistoryId = null
        )
        assertEquals("current", result.claims.single().profileType)
    }
}
