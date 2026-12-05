package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.PromptTurn
import java.io.File

internal const val DEFAULT_PHOTO_QUESTION = "이 사진을 설명해줘."

private const val GEMMA_GGUF_FILE = "google_gemma-4-E2B-it-Q4_K_M.gguf"

internal fun gemmaVisionGgufModel(models: List<File>): File? =
    models.firstOrNull { it.isFile && it.name.equals(GEMMA_GGUF_FILE, ignoreCase = true) }

/** 같은 사진에 대한 후속 질문에만 앞선 대화를 전달한다. */
internal suspend fun ChatSession.answerPhoto(
    uri: String, question: String, previous: List<ChatMessage>, onToken: (String) -> Unit
): String {
    val state = uiState.value
    val available = (state.availableModels + models.getAvailableModels()).distinct()
    val model = requireNotNull(gemmaVisionGgufModel(available)) { "모델 관리에서 Gemma 비전 모델을 추가해주세요." }
    val projector = requireNotNull(models.getProjectorFile()) { "모델 관리에서 Gemma mmproj 파일을 추가해주세요." }
    val runner = requireNotNull(visionTests) { "비전 엔진을 사용할 수 없습니다." }
    val prompt = PhotoChatPrompt(question, previous.filter { it.photoUri == uri }, dependencies.characterStylePrompt())
    val image = dependencies.preparePhoto(uri)
    return try {
        runner.run(model, projector, image, prompt, state.activeModelFile, onToken).text
            .also { require(it.isNotBlank()) { "비전 모델이 빈 응답을 반환했습니다." } }
    } finally {
        image.delete()
    }
}

/** 사진과 현재 발화를 같은 사용자 턴에 두고, 캐릭터 지침과 이전 대화는 실제 역할별로 전달한다. */
data class PhotoChatPrompt(val question: String, val history: List<ChatMessage> = emptyList(), val style: String = "") {
    internal fun format(model: File, observations: String = ""): String {
        val marker = "<__media__>"
        fun literal(text: String) = text.replace(marker, "&lt;__media__&gt;")
        return ModelPromptFormatter.formatPrompt(
            modelName = model.name,
            currentPrompt = buildString {
                if (observations.isBlank()) appendLine(marker)
                if (observations.isNotBlank()) appendLine("사진에서 확인한 특징: " + literal(observations))
                append(literal(question))
                if (observations.isNotBlank()) append("\n위에서 확인한 특징을 구체적으로 한 가지 언급하며 이 말에 짧게 답해.")
            },
            systemPrompt = listOf(literal(style), PromptRepository.text("vision/photo_chat"))
                .filter(String::isNotBlank).joinToString("\n\n"),
            history = history.takeLast(6).map { PromptTurn(it.id, literal(it.text.take(400)), it.isUser) },
            enableContextualFollowUp = false
        )
    }
}
