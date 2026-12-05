package com.example.chatagent.platform.ai.model

enum class ModelChatTemplate {
    QWEN_CHATML,
    GEMMA,
    GEMMA_4,
    LLAMA_3;

    companion object {
        fun detect(modelName: String?): ModelChatTemplate {
            val normalized = java.io.File(modelName.orEmpty()).name.lowercase()
            return when {
                Regex("gemma[-_ ]?4").containsMatchIn(normalized) -> GEMMA_4
                "gemma" in normalized -> GEMMA
                "llama-3" in normalized || "llama3" in normalized -> LLAMA_3
                else -> QWEN_CHATML
            }
        }
    }
}
