package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.classification.MemoryProfileClassifier
import com.example.chatagent.feature.memory.classification.MemoryProfileReclassification
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MemoryProfileReclassificationTest {
    private fun claim(id: String, type: String) = AtomicClaimEntity(
        id, "message", null, null, "요즘 산책하고 싶다", "최근 상태", "ACTIVITY", "[]", null, type, 1L
    )

    @Test fun reclassifiesAllExistingLabelsAndPreservesFailures() = runTest {
        val claims = listOf(claim("1", "none"), claim("2", "current"), claim("3", "preference"), claim("4", "none"))
        val responses = ArrayDeque(listOf(
            """{"profile_type":"current"}""", "not JSON",
            """{"profile_type":"none"}""", """{"profile_type":"preference"}"""
        ))
        val updates = mutableListOf<Pair<String, String>>()
        val prompts = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val report = MemoryProfileReclassification.run(claims, "gemma.gguf",
            predict = { prompts += it; responses.removeFirst() },
            update = { item, type -> updates += item.id to type; item.id != "4" },
            onProgress = { completed, total, _ -> assertEquals(4, total); progress += completed },
            claimTime = { assertEquals("message", it.sourceMessageId); 0L })

        assertEquals(4, report.attempted)
        assertEquals(2, report.succeeded)
        assertEquals(2, report.failed)
        assertEquals(listOf("1" to "current", "3" to "none", "4" to "preference"), updates)
        assertEquals(listOf(0, 1, 2, 3), progress)
        assertTrue(prompts.all { it.contains("1970-01-01T00:00:00Z") })
        assertTrue(report.message.contains("current 2 · preference 0 · none 2"))
    }

    @Test fun cancellationStopsWithoutUpdatingOrProcessingNextMemory() = runTest {
        var calls = 0
        try {
            MemoryProfileReclassification.run(listOf(claim("1", "none"), claim("2", "none")), "gemma.gguf",
                predict = { calls++; throw CancellationException("stopped") },
                update = { _, _ -> fail("cancelled inference must not update"); true },
                onProgress = { _, _, _ -> })
            fail("must propagate cancellation")
        } catch (_: CancellationException) {
            assertEquals(1, calls)
        }
    }

    @Test fun explicitPreferenceIsSavedEvenIfTheModelWouldReturnNone() = runTest {
        val source = AtomicClaimEntity("food", "message", null, null,
            "좋아하는 소시지와 치즈를 샀다.", "내가 좋아하는 소시지랑 치즈 사옴",
            "식료품", "[]", null, "none", 1L)
        var predicted = false
        val updates = mutableListOf<String>()
        val report = MemoryProfileReclassification.run(listOf(source), "gemma.gguf",
            predict = { predicted = true; """{"profile_type":"none"}""" },
            update = { _, type -> updates += type; true }, onProgress = { _, _, _ -> })
        assertFalse(predicted)
        assertEquals(listOf("preference"), updates)
        assertEquals(1, report.succeeded)
        assertEquals("preference", MemoryProfileClassifier.explicitPreferenceType(
            "콩나물오징어국밥을 더 좋아한다.", "난 콩나물오징어국밥을 더 좋아하는데"))
        assertEquals("preference", MemoryProfileClassifier.explicitPreferenceType(
            "치즈가 싫다.", "난 치즈가 싫어"))
        assertEquals(null, MemoryProfileClassifier.explicitPreferenceType(
            "국밥이 맛있었다.", "그날 국밥이 좋았어"))
    }

    @Test fun ongoingStatesBecomeCurrentWithoutChangingPastEvents() = runTest {
        val examples = listOf(
            "감기가 오래가고 있다." to "이미 많이 쉬고 있다.",
            "요즘 몸이 안 좋아서 산책이 힘들다." to "요즘 몸이 안좋아서 산책이 힘드네",
            "요즘 취업 준비 때문에 바빠서 산책을 못하고 있다." to "요즘 취준 때문에 바빠서 산책을 못하고 있네"
        )
        examples.forEach { (expression, reason) ->
            assertEquals("current", MemoryProfileClassifier.explicitType(expression, reason))
        }
        assertNull(MemoryProfileClassifier.explicitType("어제 산책했다.", "어제 걸었어"))
        assertNull(MemoryProfileClassifier.explicitType("그날 국밥이 맛있었다.", "그날 맛있었어"))

        val source = AtomicClaimEntity("cold", "message", null, null,
            examples[0].first, examples[0].second, "감기", "[]", null, "none", 1L)
        var updated = ""
        val report = MemoryProfileReclassification.run(listOf(source), "gemma.gguf",
            predict = { error("clear ongoing state should not depend on model output") },
            update = { _, type -> updated = type; true }, onProgress = { _, _, _ -> })
        assertEquals("current", updated)
        assertEquals(1, report.succeeded)
    }

    @Test fun validatesModelOutputAndPackagesPrompt() {
        assertEquals("preference", MemoryProfileClassifier.parse("<think>reasoning</think>```json\n{\"profile_type\":\"preference\"}\n```"))
        listOf("<html>error</html>", """{"profile_type":"feeling"}""",
            """{"profile_type":null}""", """{"profile_type":"none","expression":"changed"}""").forEach {
            assertTrue(runCatching { MemoryProfileClassifier.parse(it) }.isFailure)
        }
        val prompt = MemoryProfileClassifier.buildPrompt(claim("1", "preference"), "gemma.gguf")
        assertTrue(prompt.contains("요즘 산책하고 싶다"))
        assertTrue(prompt.contains("최근 상태"))
        assertFalse(prompt.contains("{{MEMORY_JSON}}"))
        assertEquals(12, MemoryProfileClassifier.promptRevision().length)
        val datedPrompt = MemoryProfileClassifier.buildPrompt(claim("1", "current"), "gemma.gguf", 0L)
        assertTrue(datedPrompt.contains("1970-01-01T00:00:00Z"))
    }
}
