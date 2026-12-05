package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.application.ProfileContextResult
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.MemoryCandidateScore
import com.example.chatagent.feature.memory.retrieval.GraphMemoryRetriever
import org.junit.Assert.*
import org.junit.Test

class ProfileContextRetentionTest {
    private fun entry(id: String, text: String, status: String = "active") =
        ProfileEntryEntity(id, "", "", "", "", "preference", "", text, status, "[]", 1L, 1L)
    private fun result(entries: List<ProfileEntryEntity>, time: Boolean = false) =
        ProfileContextResult(GraphMemoryRetriever.context(entries, time), "검색", entries.map {
            MemoryCandidateScore(it, 0.8, true, "선택")
        }, time)

    @Test fun keepPreservesRankingAndDoesNotReviveLengthExcludedCandidate() {
        val first = entry("cat", "고양이".repeat(140))
        val second = entry("walk", "산책".repeat(170))
        val excluded = entry("market", "야시장".repeat(140))
        val original = result(listOf(first, second, excluded))
        assertFalse(original.context!!.contains(excluded.statement))
        val kept = original.keep(listOf(excluded, second, first))
        assertEquals(original.context, kept.context)
        assertEquals(listOf("cat", "walk"), kept.candidates.map { it.entry.id })
        assertEquals(kept.context, kept.keep(listOf(excluded, second, first)).context)
    }

    @Test fun finalPromptExclusionDoesNotReturnOnNextKeep() {
        val cat = entry("cat", "고양이가 산다")
        val market = entry("market", "야시장에 갔다")
        val result = result(listOf(cat, market))
        val retained = result.onlyInjected(GraphMemoryRetriever.context(listOf(cat))!!)
            .keep(listOf(market, cat))
        assertEquals(listOf("cat"), retained.candidates.map { it.entry.id })
        assertNull(result.onlyInjected("").keep(listOf(cat, market)).context)
    }

    @Test fun keepRemovesDeletedAndSupersededFacts() {
        val deleted = entry("deleted", "삭제된 기억")
        val old = entry("old", "옛 선호")
        val active = entry("active", "현재 선호")
        val kept = result(listOf(deleted, old, active)).keep(listOf(
            entry("old", "옛 선호", "superseded"), active))
        assertEquals(listOf("active"), kept.candidates.map { it.entry.id })
    }

    @Test fun diagnosticsUseActualRenderingTimeAndExplainSkippedRecalculation() {
        val cat = entry("cat", "고양이가 산다")
        for (time in listOf(false, true)) {
            val kept = result(listOf(cat), time).keep(listOf(cat))
            val debug = GraphMemoryRetriever.debugText("언제?", kept.reason, kept.candidates,
                kept.context, kept.context!!, kept.includeTime)
            assertTrue(debug.contains("이전 선택 유지 · 재계산 생략 · 주입됨"))
            assertFalse(debug.contains("미주입"))
            assertEquals(time, kept.context.contains("1970-01-01"))
        }
    }
}
