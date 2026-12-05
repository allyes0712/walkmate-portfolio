package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.condition.NoteLexicalMatcher
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteLexicalMatcherTest {
    @Test
    fun fullEvidenceMatchHasPriority() {
        val result = NoteLexicalMatcher.findBestMatches("야시장 방문") { term ->
            when (term) {
                "야시장 방문" -> setOf("exact")
                "야시장" -> setOf("token")
                else -> emptySet()
            }
        }

        assertEquals(setOf("exact"), result)
    }

    @Test
    fun rareKeywordConnectsDifferentNaturalLanguagePhrases() {
        val result = NoteLexicalMatcher.findBestMatches("고양이 보러 간날") { term ->
            when (term) {
                "고양이" -> setOf("cat-history")
                "보러" -> setOf("cat-history", "market-history")
                else -> emptySet()
            }
        }

        assertEquals(setOf("cat-history"), result)
    }

    @Test
    fun noLexicalEvidenceLeavesSemanticFallbackAvailable() {
        val result = NoteLexicalMatcher.findBestMatches("잔잔하지만 힘이 있던 경험") {
            emptySet()
        }

        assertEquals(emptySet<String>(), result)
    }
}
