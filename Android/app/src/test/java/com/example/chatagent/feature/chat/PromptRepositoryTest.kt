package com.example.chatagent.feature.chat

import com.example.chatagent.capability.ai.prompt.PromptRepository
import org.junit.Assert.*
import org.junit.Test

class PromptRepositoryTest {
    @Test fun allDocumentsArePackagedAndCached() {
        listOf(
            "conversation/conversation_system",
            "conversation/conversation_guidance",
            "retrieval/request_classifier",
            "retrieval/query_extractor",
            "retrieval/recommend_extractor",
            "retrieval/conversation_context_extractor",
            "memory/memory_extraction",
            "memory/memory_topic_l1",
            "memory/memory_topic_l2",
            "memory/memory_system",
            "note/conversation_summary",
            "vision/image_inference_test"
        ).forEach {
            assertTrue(PromptRepository.text(it).isNotBlank())
            assertSame(PromptRepository.text(it), PromptRepository.text(it))
        }
    }

    @Test fun insertedValuesAreLiteralAndNeverRenderedAgain() {
        val input = "사용자 {{USER_MESSAGE}} ${'$'}1 \\ test"
        val result = PromptRepository.render("retrieval/query_extractor", mapOf(
            "USER_MESSAGE" to input, "REQUEST_JSON" to "{\"type\":\"retrieve\"}"
        ))
        assertTrue(result.contains("text:\n$input"))

    }

    @Test fun missingUnexpectedVariablesAndInvalidFilesFailClearly() {
        assertTrue(runCatching { PromptRepository.render("retrieval/query_extractor", emptyMap()) }.isFailure)
        assertTrue(runCatching { PromptRepository.render("retrieval/query_extractor", mapOf("USER_MESSAGE" to "a", "TYPO" to "b")) }.isFailure)
        assertTrue(runCatching { PromptRepository.text("../secret") }.isFailure)
        assertTrue(runCatching { PromptRepository.text("does_not_exist") }.isFailure)
    }

    @Test fun memoryTemplateUsesTurnAndHistoryContextWithNewSchema() {
        val result = PromptRepository.render("memory/memory_extraction", mapOf(
            "USER_MESSAGE" to "걷고 나니 좋아졌어",
            "HISTORY_CONTEXT" to "장소=한강공원"
        )).trimIndent()
        assertTrue(result.contains("\"memories\""))
        assertTrue(result.contains("\"historyFields\": []"))
        assertTrue(result.endsWith("반드시 JSON 객체 하나만 출력하세요."))
        assertFalse(result.contains("{{USER_MESSAGE}}"))
        assertFalse(result.contains("{{HISTORY_CONTEXT}}"))
    }
}
