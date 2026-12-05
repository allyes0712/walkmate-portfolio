package com.example.chatagent.feature.chat

import com.example.chatagent.platform.ai.model.ModelChatTemplate
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelChatTemplateTest {
    @Test
    fun detect_recognizesSupportedModelFamilies() {
        assertEquals(ModelChatTemplate.GEMMA_4, ModelChatTemplate.detect("google_gemma-4-E2B-it.gguf"))
        assertEquals(ModelChatTemplate.LLAMA_3, ModelChatTemplate.detect("Llama-3.2-1B-Instruct.gguf"))
        assertEquals(ModelChatTemplate.QWEN_CHATML, ModelChatTemplate.detect("Qwen3-1.7B.gguf"))
        assertEquals(ModelChatTemplate.QWEN_CHATML, ModelChatTemplate.detect("/models/gemma-backup/Qwen3-1.7B.gguf"))
    }
}
