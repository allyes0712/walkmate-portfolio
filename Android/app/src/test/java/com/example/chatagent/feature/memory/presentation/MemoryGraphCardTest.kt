package com.example.chatagent.feature.memory.presentation

import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class MemoryGraphCardTest {
    @Test fun sharedTopicsHaveOneNodeAndOneMemoryCanHaveTwoPaths() {
        val claims = listOf(
            claim("one", "오늘 너무 더워서 산책하기 힘들더라"),
            claim("two", "오늘도 더웠어")
        )
        val assignments = listOf(
            path("one", "WEATHER", "날씨", "더위"),
            path("one", "ACTIVITY", "활동", "산책"),
            path("two", "WEATHER", "날씨", "더위")
        )

        val graph = projectMemoryGraph(claims, assignments)

        assertEquals(2, graph.size)
        assertEquals(1, graph.single { it.key == "WEATHER" }.topics.size)
        assertEquals(listOf("one", "two"), graph.single { it.key == "WEATHER" }.topics.single().memories.map { it.id })
        assertEquals(listOf("one"), graph.single { it.key == "ACTIVITY" }.topics.single().memories.map { it.id })
    }

    private fun claim(id: String, expression: String) = AtomicClaimSnapshot(
        id, "message-$id", null, null, expression, "", "", emptyList(), null, 1L
    )

    private fun path(id: String, l1: String, label: String, l2: String) =
        MemoryTopicAssignmentSnapshot(id, l1, label, l2, l2)
}
