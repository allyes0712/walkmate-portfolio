package com.example.chatagent.capability.ai.prompt

import com.example.chatagent.platform.ai.model.ModelChatTemplate

data class PromptTurn(val id: String, val text: String, val isUser: Boolean)

object ModelPromptFormatter {

    /** 2,048-token context에서 답변 생성을 위해 남겨 두는 입력 상한(근사치). */
    internal const val MAX_ESTIMATED_INPUT_TOKENS = 1_600
    private const val COMPACT_CONVERSATION_GUIDANCE =
        "직전 사용자 발화에 먼저 짧고 자연스럽게 반응하세요. 제공된 사실만 사용하고, 필요할 때만 질문 하나를 하세요."

    private val DEFAULT_SYSTEM_PROMPT = PromptRepository.text("conversation/conversation_system")
    private val CONTEXTUAL_CONVERSATION_GUIDANCE =
        PromptRepository.text("conversation/conversation_guidance")

    /**
     * Qwen / ChatML 포맷 프롬프트 생성
     * <|im_start|>system
     * {system_prompt}<|im_end|>
     * <|im_start|>user
     * {user_message}<|im_end|>
     * <|im_start|>assistant
     */
    fun formatPrompt(
        currentPrompt: String,
        history: List<PromptTurn> = emptyList(),
        historyContext: String? = null,
        systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
        maxHistoryTurns: Int = 4,
        enableContextualFollowUp: Boolean = true,
        modelName: String? = null,
        excludedHistoryMessageIds: Set<String> = emptySet()
    ): String {
        // 화면에 먼저 추가된 현재 user/placeholder assistant turn은 아래 currentPrompt와
        // 중복되므로 history에서 반드시 제외한다.
        var recentHistory = history
            .filterNot { it.id in excludedHistoryMessageIds }
            .takeLast(maxHistoryTurns * 2)
        val template = ModelChatTemplate.detect(modelName)
        var guidance = CONTEXTUAL_CONVERSATION_GUIDANCE.takeIf { enableContextualFollowUp }
        var boundedContext = historyContext?.trim()?.takeIf { it.isNotBlank() }
        var boundedCurrentPrompt = currentPrompt.trim()

        fun render(): String {
            val systemContent = buildSystemContent(systemPrompt, guidance, boundedContext)
            return when (template) {
                ModelChatTemplate.QWEN_CHATML -> formatQwenChatMl(systemContent, recentHistory, boundedCurrentPrompt)
                ModelChatTemplate.GEMMA_4 -> formatGemma4(systemContent, recentHistory, boundedCurrentPrompt)
                ModelChatTemplate.GEMMA -> formatGemma(systemContent, recentHistory, boundedCurrentPrompt)
                ModelChatTemplate.LLAMA_3 -> formatLlama3(systemContent, recentHistory, boundedCurrentPrompt)
            }
        }

        var result = render()
        // 보조 JSON 추출처럼 follow-up guidance를 쓰지 않는 호출은 기존 프롬프트를
        // 그대로 유지한다. 아래 예산은 실제 대화 응답 생성에만 적용한다.
        if (!enableContextualFollowUp) return result

        // 가장 오래된 대화부터 제거하되 직전 한 쌍은 가능한 한 보존한다.
        while (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS && recentHistory.size > 2) {
            recentHistory = recentHistory.drop(2)
            result = render()
        }

        // 동적 context는 시작(요약/active)과 끝(response rules)을 함께 남긴다.
        if (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS && boundedContext != null) {
            val withoutContext = boundedContext
            boundedContext = null
            val baseTokens = estimatedTokenCount(render())
            val contextBudget = (MAX_ESTIMATED_INPUT_TOKENS - baseTokens - 16).coerceAtLeast(0)
            boundedContext = compactToEstimatedTokens(withoutContext, contextBudget)
                .takeIf { it.isNotBlank() }
            result = render()
        }

        // 긴 system guidance보다 현재 발화와 최소 행동 규칙을 우선한다.
        if (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS) {
            guidance = COMPACT_CONVERSATION_GUIDANCE
            result = render()
        }
        if (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS && recentHistory.isNotEmpty()) {
            recentHistory = emptyList()
            result = render()
        }
        if (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS && boundedContext != null) {
            boundedContext = null
            result = render()
        }
        if (estimatedTokenCount(result) > MAX_ESTIMATED_INPUT_TOKENS) {
            val originalPrompt = boundedCurrentPrompt
            boundedCurrentPrompt = ""
            val promptBudget = (MAX_ESTIMATED_INPUT_TOKENS - estimatedTokenCount(render()) - 8)
                .coerceAtLeast(32)
            boundedCurrentPrompt = compactToEstimatedTokens(originalPrompt, promptBudget)
            result = render()
        }
        return result
    }

    private fun buildSystemContent(
        systemPrompt: String,
        guidance: String?,
        historyContext: String?
    ): String = buildString {
        append(escapeControlTokens(systemPrompt.trim()))
        if (!guidance.isNullOrBlank()) append("\n\n").append(guidance)
        if (!historyContext.isNullOrBlank()) {
            append("\n\n[DYNAMIC CONTEXT]\n")
            append(escapeControlTokens(historyContext.trim()))
        }
    }

    /**
     * 네이티브 tokenizer API가 노출되지 않아 문자군별 보수 가중치로 입력 토큰을 계산한다.
     * 한글/CJK는 0.75, ASCII는 0.25 token 정도로 잡고 기타 Unicode는 1 token으로 잡는다.
     */
    internal fun estimatedTokenCount(text: String): Int {
        val quarterTokenUnits = text.sumOf(::quarterTokenUnits)
        return (quarterTokenUnits + 3) / 4
    }

    private fun compactToEstimatedTokens(text: String, maxTokens: Int): String {
        if (maxTokens <= 0) return ""
        if (estimatedTokenCount(text) <= maxTokens) return text
        val marker = "\n…(일부 생략)…\n"
        val markerTokens = estimatedTokenCount(marker)
        val contentBudget = (maxTokens - markerTokens).coerceAtLeast(0)
        if (contentBudget == 0) return ""
        val prefix = takeByEstimatedTokens(text, contentBudget * 2 / 3, fromEnd = false)
        val suffix = takeByEstimatedTokens(text, contentBudget - estimatedTokenCount(prefix), fromEnd = true)
        return prefix.trimEnd() + marker + suffix.trimStart()
    }

    private fun takeByEstimatedTokens(text: String, maxTokens: Int, fromEnd: Boolean): String {
        if (maxTokens <= 0) return ""
        val chars = if (fromEnd) text.reversed() else text
        val builder = StringBuilder()
        val maxUnits = maxTokens * 4
        var usedUnits = 0
        for (char in chars) {
            val units = quarterTokenUnits(char)
            if (usedUnits + units > maxUnits) break
            usedUnits += units
            builder.append(char)
        }
        return if (fromEnd) builder.reverse().toString() else builder.toString()
    }

    private fun quarterTokenUnits(char: Char): Int = when {
        char.isWhitespace() -> 1
        char.code in 0xAC00..0xD7A3 || char.code in 0x3400..0x9FFF -> 3
        char.code < 128 -> 1
        else -> 4
    }

    private fun formatQwenChatMl(
        systemContent: String,
        history: List<PromptTurn>,
        currentPrompt: String
    ): String = buildString {
        append("<|im_start|>system\n")
        append(systemContent)
        append("<|im_end|>\n")
        history.forEach { msg ->
            append("<|im_start|>${if (msg.isUser) "user" else "assistant"}\n")
            append(escapeControlTokens(msg.text.trim()))
            append("<|im_end|>\n")
        }
        append("<|im_start|>user\n")
        append(escapeControlTokens(currentPrompt.trim()))
        append("<|im_end|>\n")
        append("<|im_start|>assistant\n<think>\n\n</think>\n")
    }

    private fun formatGemma4(systemContent: String, history: List<PromptTurn>, currentPrompt: String): String = buildString {
        append("<|turn>system\n")
        append(systemContent)
        append("<turn|>\n")
        history.forEach { msg ->
            append("<|turn>${if (msg.isUser) "user" else "model"}\n")
            append(escapeControlTokens(msg.text.trim()))
            append("<turn|>\n")
        }
        append("<|turn>user\n")
        append(escapeControlTokens(currentPrompt.trim()))
        append("<turn|>\n<|turn>model\n")
    }

    private fun formatGemma(
        systemContent: String,
        history: List<PromptTurn>,
        currentPrompt: String
    ): String = buildString {
        append("<bos><start_of_turn>user\n")
        append(systemContent)
        append("<end_of_turn>\n")
        history.forEach { msg ->
            append("<start_of_turn>${if (msg.isUser) "user" else "model"}\n")
            append(escapeControlTokens(msg.text.trim()))
            append("<end_of_turn>\n")
        }
        append("<start_of_turn>user\n")
        append(escapeControlTokens(currentPrompt.trim()))
        append("<end_of_turn>\n<start_of_turn>model\n")
    }

    private fun formatLlama3(
        systemContent: String,
        history: List<PromptTurn>,
        currentPrompt: String
    ): String = buildString {
        append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n")
        append(systemContent)
        append("<|eot_id|>")
        history.forEach { msg ->
            append("<|start_header_id|>${if (msg.isUser) "user" else "assistant"}<|end_header_id|>\n\n")
            append(escapeControlTokens(msg.text.trim()))
            append("<|eot_id|>")
        }
        append("<|start_header_id|>user<|end_header_id|>\n\n")
        append(escapeControlTokens(currentPrompt.trim()))
        append("<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n")
    }

    private fun escapeControlTokens(text: String): String = text
        .replace("<|turn>", "＜|turn>")
        .replace("<turn|>", "＜turn|>")
        .replace("<|channel>", "＜|channel>")
        .replace("<channel|>", "＜channel|>")
        .replace("<|tool_call>", "＜|tool_call>")
        .replace("<tool_call|>", "＜tool_call|>")
        .replace("<|im_start|>", "＜|im_start|>")
        .replace("<|im_end|>", "＜|im_end|>")
        .replace("<|endoftext|>", "＜|endoftext|>")
        .replace("<|begin_of_text|>", "＜|begin_of_text|>")
        .replace("<|start_header_id|>", "＜|start_header_id|>")
        .replace("<|end_header_id|>", "＜|end_header_id|>")
        .replace("<|eot_id|>", "＜|eot_id|>")
        .replace("<start_of_turn>", "＜start_of_turn>")
        .replace("<end_of_turn>", "＜end_of_turn>")
}
