package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.application.GraphRebuildSnapshot
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphRebuildSnapshotTest {
    @Test fun beforeAfterIncludesReadableTopicPathsAndRelationChanges() {
        val claim = AtomicClaimEntity("a", "message-a", null, null,
            "치즈를 좋아한다", "", "치즈", "[]", null, "preference", 1L)
        val before = GraphRebuildSnapshot.from(listOf(claim), listOf(
            MemoryTopicAssignmentEntity("a", "FOOD", "음식", "food", "음식", 1L)),
            emptyList(), emptyList())
        val after = GraphRebuildSnapshot.from(listOf(claim), listOf(
            MemoryTopicAssignmentEntity("a", "FOOD", "음식", "cheese", "치즈", 2L)),
            emptyList(), listOf(MemoryClaimRelationEntity("FOOD", "cheese", "a", "b", "REFINES", 2L)))
        assertTrue(before.summary.contains("L2 1개"))
        assertTrue(before.assignments.any { it.l2Label == "음식" })
        assertTrue(after.assignments.any { it.l2Label == "치즈" })
        assertTrue(after.claims.any { it.expression == "치즈를 좋아한다" })
        assertTrue(after.changesFrom(before).contains("연결 추가 1 · 제거 1"))
        assertTrue(after.changesFrom(before).contains("관계 추가 1"))
    }
}
