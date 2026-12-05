package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.classification.L2Candidate
import com.example.chatagent.feature.memory.classification.MemoryL2Cleaner
import com.example.chatagent.feature.memory.classification.MemoryL3Cleaner
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryGraphCleaningTest {
    private val topics = listOf(
        L2Candidate("WORK", "업무", "취준", "취준"),
        L2Candidate("WORK", "업무", "취업준비", "취업 준비"),
        L2Candidate("WORK", "업무", "프로젝트", "프로젝트")
    )

    private fun claim(id: String) = AtomicClaimEntity(
        id, "message-$id", null, null, id, id, "주제", "[]", null, "current", 1L)

    @Test fun l2MergeRequiresCompleteNonOverlappingPartition() {
        val groups = MemoryL2Cleaner.parse(
            """{"groups":[{"canonical_id":"t2","member_ids":["t1","t2"]},{"canonical_id":"t3","member_ids":["t3"]}]}""",
            topics)
        assertEquals("취업준비", groups.first().canonical.l2Key)
        assertEquals(2, groups.first().members.size)
        assertThrows(IllegalArgumentException::class.java) {
            MemoryL2Cleaner.parse("""{"groups":[{"canonical_id":"t1","member_ids":["t1","t2"]}]}""", topics)
        }
    }

    @Test fun l2SingletonMemberIdIsAcceptedWithoutLosingPartitionValidation() {
        val raw = """{"groups":[{"canonical_id":"t1","member_id":"t1"},
            {"canonical_id":"t2","member_ids":["t2"]},
            {"canonical_id":"t3","member_id":"t3"}]}"""
        assertEquals(3, MemoryL2Cleaner.parse(raw, topics).size)
        assertTrue(MemoryL2Cleaner.retryPrompt(topics, "gemma.gguf").contains("member_ids"))
    }

    @Test fun supersedesOnlySameScopeConflictWithDifferentReliableTimes() {
        val claims = listOf(claim("old"), claim("new"))
        val topic = L2Candidate("FOOD", "음식", "치즈", "치즈")
        val same = MemoryL3Cleaner.parse(
            """{"relations":[{"source_id":"m2","target_id":"m1","type":"CONTRADICTS","same_scope":true}]}""",
            claims)
        val resolved = MemoryL3Cleaner.resolve(topic, same, mapOf("old" to 1L, "new" to 2L), 3L)
        assertEquals(setOf("CONTRADICTS", "SUPERSEDES"), resolved.map { it.relationType }.toSet())
        assertEquals("new", resolved.single { it.relationType == "SUPERSEDES" }.sourceClaimId)
        assertEquals("old", resolved.single { it.relationType == "SUPERSEDES" }.targetClaimId)
        assertEquals(1, MemoryL3Cleaner.resolve(topic, same, mapOf("old" to 1L, "new" to 1L), 3L).size)

        val different = MemoryL3Cleaner.parse(
            """{"relations":[{"source_id":"m2","target_id":"m1","type":"CONTRADICTS","same_scope":false}]}""",
            claims)
        assertTrue(MemoryL3Cleaner.resolve(topic, different, mapOf("old" to 1L, "new" to 2L), 3L).isEmpty())
    }

    @Test fun rejectsModelGeneratedSupersedesAndUnknownClaimIds() {
        val claims = listOf(claim("a"), claim("b"))
        assertThrows(IllegalArgumentException::class.java) {
            MemoryL3Cleaner.parse("""{"relations":[{"source_id":"m2","target_id":"m1","type":"SUPERSEDES"}]}""", claims)
        }
        assertThrows(IllegalStateException::class.java) {
            MemoryL3Cleaner.parse("""{"relations":[{"source_id":"m3","target_id":"m1","type":"EQUIVALENT"}]}""", claims)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoryL3Cleaner.parse("""{"relations":[
                {"source_id":"m1","target_id":"m2","type":"EQUIVALENT"},
                {"source_id":"m1","target_id":"m2","type":"CONTRADICTS","same_scope":true}
            ]}""", claims)
        }
    }
}
