package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.capability.ai.prompt.PromptRepository

object ChatPromptPolicy {
    val SYSTEM_PROMPT get() = PromptRepository.text("conversation/conversation_system")

    val CONTEXTUAL_CONVERSATION_GUIDANCE get() =
        PromptRepository.text("conversation/conversation_guidance")

    fun withCharacter(stylePrompt: String, basePolicy: String = SYSTEM_PROMPT): String {
        if (stylePrompt.isBlank()) return basePolicy
        return buildString {
            append(basePolicy.trim())
            append("\n\n[캐릭터 표현 지침]\n")
            append(stylePrompt.trim())
            append("\n\n캐릭터 지침은 표현 방식에만 적용하세요. 사실과 답변 작업 규칙을 지키고, 사용자가 존댓말을 사용해도 친근한 반말을 유지하세요.")
            append("\n이전 대화의 캐릭터 말투보다 현재 캐릭터 지침을 따르세요.")
        }
    }
}
