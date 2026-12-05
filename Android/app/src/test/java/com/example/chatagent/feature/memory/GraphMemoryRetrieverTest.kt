package com.example.chatagent.feature.memory

import com.example.chatagent.feature.chat.FakeMemory
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.memory.retrieval.GraphMemoryRetriever
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class GraphMemoryRetrieverTest {
    private fun fact(id: String, type: String = "none", at: Long = 1) =
        AtomicClaimEntity(id, "msg-$id", null, null, id, "", "", "[]", null, type, at)
    private fun relation(source: String, target: String, type: String) =
        MemoryClaimRelationEntity("", "", source, target, type, 1)

    @Test fun debugDistinguishesSelectedFromActuallyInjected() = runTest {
        val store = FakeMemory().apply { atomicClaims += fact("기억 본문") }
        val entry = GraphMemoryRetriever.candidates(store, emptyList(), 3).single()
        val rows = listOf(com.example.chatagent.feature.memory.profile.MemoryCandidateScore(entry, 0.81234, true, "선택"))
        val context = GraphMemoryRetriever.context(listOf(entry))!!
        val injected = GraphMemoryRetriever.debugText("질문", "검색 완료", rows, context, context)
        assertTrue(injected.contains("0.8123 · 주입됨"))
        assertTrue(injected.contains("임베딩 검색 입력"))
        assertTrue(injected.contains("질문"))
        assertTrue(GraphMemoryRetriever.debugText("질문", "", rows, context, "")
            .contains("최종 프롬프트에서 제외"))
        assertTrue(GraphMemoryRetriever.debugText("질문", "", rows, null, "")
            .contains("기억 길이 제한으로 미주입"))
    }

    @Test fun allTypesAndHistoricalStatesWorkWithoutProfilesOrTopics() = runTest {
        val store = FakeMemory().apply {
            atomicClaims += fact("공원에 고양이가 산다")
            atomicClaims += fact("고양이를 보러 다녔다", "current")
            atomicClaims += fact("고양이를 좋아한다", "preference")
        }
        val now = ProfilePostProcessor.CURRENT_REVIEW_MS + 2
        val entries = GraphMemoryRetriever.candidates(store, emptyList(), now)
        val selected = GraphMemoryRetriever.select("고양이", entries, now, "graph-types",
            { floatArrayOf(1f) }, { floatArrayOf(1f) })
        assertEquals(3, selected.size)
        assertTrue(store.profileEntries.isEmpty())
        val context = GraphMemoryRetriever.context(selected)!!
        assertTrue(context.contains("- 공원에 고양이가 산다"))
        assertTrue(context.contains("과거 상태 · 현재 확인 필요"))
        assertFalse(context.contains("1970-01-01"))
        assertTrue(GraphMemoryRetriever.context(selected, includeTime = true)!!.contains("1970-01-01"))
    }

    @Test fun historyDetailsRequireMatchingExtractorField() = runTest {
        val store = FakeMemory().apply {
            atomicClaims += AtomicClaimEntity("cat", "msg", "history", null, "공원에 고양이가 산다", "", "",
                "[\"LOCATION\",\"WEATHER\",\"WALK\"]", null, "none", 1)
        }
        val histories = listOf(com.example.chatagent.feature.history.domain.HistoryItem(
            id = "history", locationAddress = "서울숲", weather = "맑음", temperature = 20f,
            isWalkRecord = true, walkDistanceMeters = 1234f, walkDurationSeconds = 600))
        val plain = GraphMemoryRetriever.candidates(store, histories, 2).single()
        assertEquals("공원에 고양이가 산다", plain.statement)
        val weather = GraphMemoryRetriever.candidates(store, histories, 2, setOf("WEATHER")).single()
        assertTrue(weather.statement.contains("20.0°C"))
        assertFalse(weather.statement.contains("서울숲"))
        assertFalse(weather.statement.contains("1234"))
        val location = GraphMemoryRetriever.candidates(store, histories, 2, setOf("LOCATION")).single()
        assertTrue(location.statement.contains("서울숲"))
        assertFalse(location.statement.contains("20.0°C"))
        val duration = GraphMemoryRetriever.candidates(store, histories, 2, setOf("DURATION")).single()
        assertTrue(duration.statement.contains("10분"))
        assertFalse(duration.statement.contains("1234"))
    }

    @Test fun crossTypeReplacementAndConflictsAreAppliedBeforeInjection() = runTest {
        val store = FakeMemory().apply {
            atomicClaims += fact("old", "preference")
            atomicClaims += fact("new", "none", 2)
            atomicClaims += fact("a")
            atomicClaims += fact("b", "current")
            claimRelations += relation("new", "old", "SUPERSEDES")
            claimRelations += relation("a", "b", "CONTRADICTS")
        }
        val entries = GraphMemoryRetriever.candidates(store, emptyList(), 3)
        val selected = GraphMemoryRetriever.select("query", entries, 3, "graph-relations",
            { floatArrayOf(1f) }, { floatArrayOf(1f) })
        assertEquals(listOf("new"), selected.map { it.statement })
    }

    @Test fun equivalentGeneralFactsMergeAndUnrelatedFactIsNotInjected() = runTest {
        val store = FakeMemory().apply {
            atomicClaims += fact("a")
            atomicClaims += fact("b", at = 2)
            atomicClaims += fact("unrelated")
            claimRelations += relation("a", "b", "EQUIVALENT")
        }
        val entries = GraphMemoryRetriever.candidates(store, emptyList(), 3)
        assertEquals(2, entries.size)
        val selected = GraphMemoryRetriever.select("query", entries, 3, "graph-equivalent",
            { floatArrayOf(1f, 0f) }, { if (it == "unrelated") floatArrayOf(0f, 1f) else floatArrayOf(1f, 0f) })
        assertEquals(1, selected.size)
        assertEquals("[\"a\",\"b\"]", selected.single().sourceClaimIds)
    }
}
