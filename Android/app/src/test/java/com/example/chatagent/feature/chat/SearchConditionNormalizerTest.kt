package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.condition.SearchConditionNormalizer
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchConditionNormalizerTest {
    @Test
    fun eventPhraseDoesNotAlsoRequireAnUnverifiedAddress() {
        val location = QueryCondition("LOCATION", "야시장", "야시장")
        val activity = QueryCondition("NOTE", "야시장 간 날", "야시장 간 날")

        val result = SearchConditionNormalizer.normalize(
            listOf(location, activity),
            mapOf(location to emptySet(), activity to emptySet())
        )

        assertEquals(listOf(activity), result.conditions)
        assertEquals(listOf(location), result.removed)
    }

    @Test
    fun verifiedLongNoteRemovesEmptySubsumedConditions() {
        val weakActivity = QueryCondition("NOTE", "간", "간")
        val misplacedLocation = QueryCondition("LOCATION", "야시장", "야시장")
        val eventNote = QueryCondition("NOTE", "야시장 간 날", "야시장 간 날")

        val result = SearchConditionNormalizer.normalize(
            conditions = listOf(weakActivity, misplacedLocation, eventNote),
            sqlMatches = mapOf(
                weakActivity to emptySet(),
                misplacedLocation to emptySet(),
                eventNote to setOf("night-market")
            )
        )

        assertEquals(listOf(eventNote), result.conditions)
        assertEquals(listOf(weakActivity, misplacedLocation), result.removed)
    }

    @Test
    fun realLocationSqlMatchIsKeptAlongsideEventNote() {
        val location = QueryCondition("LOCATION", "성수", "성수")
        val eventNote = QueryCondition("NOTE", "성수 야시장 간 날", "성수 야시장 간 날")

        val result = SearchConditionNormalizer.normalize(
            conditions = listOf(location, eventNote),
            sqlMatches = mapOf(
                location to setOf("night-market"),
                eventNote to setOf("night-market")
            )
        )

        assertEquals(listOf(location, eventNote), result.conditions)
        assertTrue(result.removed.isEmpty())
    }

    @Test
    fun unverifiedEventNoteSuppressesDuplicateUnverifiedLocation() {
        val location = QueryCondition("LOCATION", "야시장", "야시장")
        val eventNote = QueryCondition("NOTE", "야시장 간 날", "야시장 간 날")

        val result = SearchConditionNormalizer.normalize(
            conditions = listOf(location, eventNote),
            sqlMatches = mapOf(location to emptySet(), eventNote to emptySet())
        )

        assertEquals(listOf(eventNote), result.conditions)
        assertEquals(listOf(location), result.removed)
    }
}
