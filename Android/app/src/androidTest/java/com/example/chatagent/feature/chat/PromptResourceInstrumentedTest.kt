package com.example.chatagent.feature.chat

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PromptResourceInstrumentedTest {
    @Test fun packagedDocumentsLoadOnAndroidAndRenderWithExistingFormatter() {
        listOf(
            "conversation/conversation_system",
            "conversation/conversation_guidance",
            "retrieval/search_query",
            "memory/memory_extraction",
            "retrieval/search_system",
            "memory/memory_system",
            "note/conversation_summary",
            "vision/image_inference_test"
        ).forEach {
            assertTrue(it, PromptRepository.text(it).isNotBlank())
        }
        val prompt = PromptTemplateHelper.formatPrompt("안녕", modelName = "qwen")
        assertTrue(prompt.contains(PromptRepository.text("conversation/conversation_system")))
        assertTrue(prompt.contains("<|im_start|>user\n안녕<|im_end|>"))
        assertTrue(PromptRepository.render("retrieval/search_query", mapOf("USER_MESSAGE" to "{{USER_MESSAGE}}"))
            .endsWith("{{USER_MESSAGE}}"))
    }
}
