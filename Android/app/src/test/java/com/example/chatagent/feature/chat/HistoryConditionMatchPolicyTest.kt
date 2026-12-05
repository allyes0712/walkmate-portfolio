package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.condition.HistoryConditionMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryConditionMatchPolicyTest {
    @Test
    fun structuredFieldsRequireSqlMatchEvenWithHighCosine() {
        listOf("DATE", "TIME", "ACTIVITY", "LOCATION", "WEATHER", "MEDIA").forEach { field ->
            assertFalse(
                "$field must not use embedding similarity as aggregate membership",
                HistoryConditionMatcher.matches(
                    field = field,
                    sqlMatched = false,
                    semanticScore = 0.99f,
                    minimumSemanticScore = 0.35f
                )
            )
        }
    }

    @Test
    fun semanticTextFieldsCanUseCosineFallback() {
        listOf("NOTE", "ROUTE", "MOOD").forEach { field ->
            assertTrue(
                "$field should allow semantic fallback",
                HistoryConditionMatcher.matches(
                    field = field,
                    sqlMatched = false,
                    semanticScore = 0.8f,
                    minimumSemanticScore = 0.35f
                )
            )
        }
    }

    @Test
    fun semanticFallbackStillRequiresThreshold() {
        assertFalse(
            HistoryConditionMatcher.matches(
                field = "NOTE",
                sqlMatched = false,
                semanticScore = 0.2f,
                minimumSemanticScore = 0.35f
            )
        )
    }

    @Test
    fun lexicalSqlResultDisablesSemanticFallbackForOtherRecords() {
        assertFalse(
            HistoryConditionMatcher.matches(
                field = "NOTE",
                sqlMatched = false,
                sqlMatchAvailable = true,
                semanticScore = 0.99f,
                minimumSemanticScore = 0.35f
            )
        )
    }

    @Test
    fun sqlMatchAlwaysSatisfiesCondition() {
        assertTrue(
            HistoryConditionMatcher.matches(
                field = "LOCATION",
                sqlMatched = true,
                semanticScore = null,
                minimumSemanticScore = 0.35f
            )
        )
    }

    @Test
    fun unknownFieldsDefaultToSqlOnly() {
        assertFalse(
            HistoryConditionMatcher.matches(
                field = "NEW_FIELD",
                sqlMatched = false,
                semanticScore = 1f,
                minimumSemanticScore = 0.35f
            )
        )
    }
}
