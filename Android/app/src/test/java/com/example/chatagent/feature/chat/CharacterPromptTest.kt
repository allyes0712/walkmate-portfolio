package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.prompt.ChatPromptPolicy
import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.capability.character.domain.CharacterCatalog
import org.junit.Assert.*
import org.junit.Test

class CharacterPromptTest {
    @Test fun changingCharacterReplacesPersonaInConversationAndRecommendationPrompts() {
        val rabbit = CharacterCatalog.find("rabbit")!!
        val guinea = CharacterCatalog.find("guinea")!!
        for (recommendation in listOf(false, true)) {
            val base = if (recommendation) "확인된 추천 데이터만 사용하세요." else ChatPromptPolicy.SYSTEM_PROMPT
            fun format(style: String) = PromptTemplateHelper.formatPrompt(
                currentPrompt = "오늘 산책은 어때?",
                systemPrompt = ChatPromptPolicy.withCharacter(style, base),
                enableContextualFollowUp = !recommendation
            )
            val before = format(rabbit.stylePrompt)
            val after = format(guinea.stylePrompt)
            assertTrue(before.contains(rabbit.stylePrompt))
            assertTrue(after.contains(guinea.stylePrompt))
            assertFalse(after.contains(rabbit.stylePrompt))
            assertTrue(after.contains(base))
            assertTrue(after.contains("친근한 반말을 유지하세요"))
        }
    }

    @Test fun missingPersonaKeepsOriginalPolicy() {
        assertEquals("기존 정책", ChatPromptPolicy.withCharacter("  ", "기존 정책"))
    }
}
