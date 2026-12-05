package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.classification.MemoryTopicPair
import com.example.chatagent.feature.memory.classification.MemoryTopicReclassification
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MemoryTopicReclassificationTest {
    @Test fun replacesOldFoodLinkForColdMemoryWithTwoStages() = runTest {
        val cold = claim("cold", "감기가 오래가고 있다.").let {
            AtomicClaimEntity(it.id, it.sourceMessageId, null, null, it.expression,
                "이미 많이 쉬고 있다.", "감기", "[]", null, "current", 1L)
        }
        val old = MemoryTopicAssignmentEntity("cold", "FOOD", "음식", "굴국밥", "굴국밥", 1L)
        var replacement: List<MemoryTopicPair>? = null
        val prompts = mutableListOf<String>()
        val result = MemoryTopicReclassification.run(listOf(cold), "gemma.gguf",
            predict = { prompt ->
                prompts += prompt
                if (prompts.size == 1) """{"l1":["health"]}"""
                else """{"topics":[{"l1":"health","l2":"감기"}]}"""
            },
            existing = { listOf(old) }, replace = { _, pairs -> replacement = pairs },
            onProgress = { _, _, _ -> })
        assertEquals(1, result.succeeded)
        assertEquals(2, prompts.size)
        assertTrue(prompts[1].contains("\"selected_l1\": [\"health\"]"))
        assertEquals(listOf("HEALTH" to "감기"), replacement!!.map { it.l1Key to it.l2Label })
    }

    private fun claim(id: String, text: String) = AtomicClaimEntity(
        id, "message", null, null, text, text, "바쁨", "[]", null, "none", 1L)

    @Test fun rebuildsSavedLinksAndRetainsOldLinksOnInvalidOutput() = runTest {
        val busy = claim("busy", "요즘 취준 때문에 바빠서 산책을 못하고 있다")
        val other = claim("other", "오늘 비가 왔다")
        val old = MemoryTopicAssignmentEntity("busy", "ACTIVITY", "활동", "산책", "산책", 1L)
        val replaced = mutableMapOf<String, List<MemoryTopicPair>>()
        val responses = ArrayDeque(listOf(
            """{"l1":["work"]}""",
            """{"topics":[{"l1":"work","l2":"취업 준비"}]}""",
            "invalid", "invalid"
        ))
        val report = MemoryTopicReclassification.run(listOf(busy, other), "gemma.gguf",
            predict = { responses.removeFirst() }, existing = { listOf(old) },
            replace = { id, topics -> replaced[id] = topics }, onProgress = { _, _, _ -> })
        assertEquals(2, report.attempted)
        assertEquals(1, report.succeeded)
        assertEquals(1, report.failed)
        assertEquals(setOf("WORK" to "취업 준비"),
            replaced["busy"]!!.map { it.l1Key to it.l2Label }.toSet())
        assertFalse(replaced.containsKey("other"))
        assertTrue(report.message.contains("기존 연결을 유지"))
    }

    @Test fun cancellationStopsBeforeReplacement() = runTest {
        var replacements = 0
        try {
            MemoryTopicReclassification.run(listOf(claim("busy", "산책")), "gemma.gguf",
                predict = { throw CancellationException("stop") }, existing = { emptyList() },
                replace = { _, _ -> replacements++ }, onProgress = { _, _, _ -> })
            fail("cancellation should propagate")
        } catch (_: CancellationException) {
            assertEquals(0, replacements)
        }
    }
}
