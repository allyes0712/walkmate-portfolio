package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.memory.profile.RelevantProfileSelector
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RelevantProfileSelectorTest {
    private fun entry(id: String, type: String = "preference", status: String = "active", at: Long = 100) =
        ProfileEntryEntity(id, "", "", "", "", type, "", id, status, "[]", at, 0)

    @Test fun debugScoresExplainThresholdRankAndUnscoredConflict() = runTest {
        val entries = (1..7).map { entry("rank-$it", at = it.toLong()) } +
            entry("low") + entry("conflict", status = "conflict") + entry("invalid")
        var rows = emptyList<com.example.chatagent.feature.memory.profile.MemoryCandidateScore>()
        RelevantProfileSelector.select("query", entries, 101, "debug-scores",
            { floatArrayOf(1f, 0f) }, {
                when (it) {
                    "low" -> floatArrayOf(0f, 1f)
                    "invalid" -> floatArrayOf(0f, 0f)
                    else -> floatArrayOf(1f, 0f)
                }
            }, onCandidates = { rows = it })
        assertEquals(10, rows.size)
        assertEquals(3, rows.count { it.selected })
        assertEquals(1.0, rows.first().score!!, 0.0001)
        assertEquals("상위 3개 제한", rows.single { it.entry.id == "rank-1" }.reason)
        assertEquals("기준 미달", rows.single { it.entry.id == "low" }.reason)
        assertEquals(0.0, rows.single { it.entry.id == "low" }.score!!, 0.0001)
        assertEquals("충돌", rows.single { it.entry.id == "conflict" }.reason)
        assertNull(rows.single { it.entry.id == "conflict" }.score)
        assertEquals("유효 벡터 없음", rows.single { it.entry.id == "invalid" }.reason)
    }

    @Test fun semanticBodyMatchWithoutTopicAndUnrelatedCurrentExcluded() = runTest {
        val quiet = entry("사람 많은 장소는 피하는 편")
        val unrelated = entry("취업 준비 중이다", "current")
        val documents = mutableListOf<String>()
        val selected = RelevantProfileSelector.select("조용한 데서 쉬고 싶어", listOf(quiet, unrelated),
            101, "semantic-test", { floatArrayOf(1f, 0f) }, {
                documents += it
                if (it == quiet.statement) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f)
            })
        assertEquals(listOf(quiet), selected)
        assertEquals(setOf(quiet.statement, unrelated.statement), documents.toSet())
        assertTrue(RelevantProfileSelector.context(selected)!!.contains(quiet.statement))
    }

    @Test fun staleConflictingAndSupersededFactsAreNotEmbedded() = runTest {
        val entries = listOf(entry("old", "current", at = 0), entry("conflict", status = "conflict"),
            entry("replaced", status = "superseded"))
        val result = RelevantProfileSelector.select("질문", entries, ProfilePostProcessor.CURRENT_REVIEW_MS + 1,
            "invalid-status", { error("No query embedding expected") }, { error("No document embedding expected") })
        assertTrue(result.isEmpty())
        assertNull(RelevantProfileSelector.context(result))
    }

    @Test fun invalidVectorsAndBelowThresholdReturnNoFacts() = runTest {
        for (vector in listOf(floatArrayOf(0f, 1f), floatArrayOf(0f, 0f), floatArrayOf(Float.NaN, 0f), floatArrayOf(1f))) {
            val result = RelevantProfileSelector.select("질문", listOf(entry(vector.contentToString())), 101,
                "invalid-vectors", { floatArrayOf(1f, 0f) }, { vector })
            assertTrue(result.isEmpty())
        }
    }

    @Test fun selectionLimitsCountAndContextLengthAndKeepsNewestDuplicate() = runTest {
        val entries = (1..10).map { entry("fact-$it", at = it.toLong()) } + entry("fact-10", at = 99)
        val result = RelevantProfileSelector.select("query", entries, 101, "limits",
            { floatArrayOf(1f) }, { floatArrayOf(1f) })
        assertEquals(3, result.size)
        assertEquals(99L, result.first().latestSourceMessageAt)
        assertTrue(RelevantProfileSelector.context(result)!!.length <= 1100)
        val longFacts = (1..6).map { entry("$it".repeat(300)) }
        assertTrue(RelevantProfileSelector.context(longFacts)!!.length <= 1100)
    }

    @Test fun cacheSeparatesModelsAndChangedStatements() = runTest {
        var calls = 0
        suspend fun search(model: String, statement: String) = RelevantProfileSelector.select(
            "query", listOf(entry(statement)), 101, model, { floatArrayOf(1f) }, { calls++; floatArrayOf(1f) })
        search("cache-a", "first")
        search("cache-a", "first")
        search("cache-b", "first")
        search("cache-b", "changed")
        assertEquals(3, calls)
    }
}
