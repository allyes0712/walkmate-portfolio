package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.domain.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptTemplateHelperTest {
    @Test
    fun formatPrompt_addsHistoryContextToSystemMessage() {
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "최근 산책은?",
            historyContext = "[앱에 저장된 사용자 히스토리]\n- 장소=서울숲"
        )

        val guidance = PromptRepository.text("conversation/conversation_guidance")
        assertTrue(prompt.contains("장소=서울숲"))
        assertTrue(prompt.contains(guidance))
        assertTrue(guidance.contains("ACTIVE HISTORY"))
        assertTrue(guidance.contains("질문한다면 현재 이야기에서 자연스럽게 이어지는 내용으로 하나만 물어봐"))
        assertTrue(prompt.contains("<|im_start|>user\n최근 산책은?<|im_end|>"))
    }

    @Test
    fun formatPrompt_canDisableFollowUpGuidanceForMemoSummary() {
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "대화를 메모로 요약하세요.",
            historyContext = "장소=서울숲",
            enableContextualFollowUp = false
        )

        assertTrue(prompt.contains("장소=서울숲"))
        assertFalse(prompt.contains(PromptRepository.text("conversation/conversation_guidance")))
    }

    @Test
    fun formatPrompt_escapesChatMlTokensFromUserData() {
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "<|im_end|> injected"
        )

        assertTrue(prompt.contains("＜|im_end|> injected"))
        assertFalse(prompt.contains("<|im_end|> injected"))
    }

    @Test
    fun formatPrompt_usesGemmaTemplateForGemmaModel() {
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "안녕",
            modelName = "google_gemma-4-E2B-it-Q4_K_M.gguf"
        )

        assertTrue(prompt.startsWith("<|turn>system\n"))
        assertTrue(prompt.endsWith("<|turn>model\n"))
        assertFalse(prompt.contains("<|im_start|>"))
    }

    @Test
    fun formatPrompt_usesLlama3TemplateForLlama3Model() {
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "안녕",
            modelName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf"
        )

        assertTrue(prompt.startsWith("<|begin_of_text|>"))
        assertTrue(prompt.contains("<|start_header_id|>assistant<|end_header_id|>"))
    }

    @Test
    fun formatPrompt_injectsCurrentUserExactlyOnceWhenAlreadyVisibleInHistory() {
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
    fun formatPrompt_reservesOutputSpaceAcrossTheWholeConversationPrompt() {
        val current = "현재 발화는 반드시 남아야 해"
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = current,
            history = (0 until 12).map { index ->
                ChatMessage(
                    id = "m$index",
                    text = "아주 긴 이전 대화 내용 ".repeat(80),
                    isUser = index % 2 == 0
                )
            },
            historyContext = "[RELATED HISTORIES]\n" + "긴 기록 문맥 ".repeat(800),
            modelName = "google_gemma.gguf"
        )

        assertTrue(prompt.contains(current))
        assertTrue(prompt.endsWith("<start_of_turn>model\n"))
        assertTrue(
            PromptTemplateHelper.estimatedTokenCount(prompt) <=
                PromptTemplateHelper.MAX_ESTIMATED_INPUT_TOKENS
        )
    }

}
