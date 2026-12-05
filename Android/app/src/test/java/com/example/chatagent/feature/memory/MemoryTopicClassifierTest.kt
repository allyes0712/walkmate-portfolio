package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.classification.MemoryTopicClassifier
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.test.runTest

class MemoryTopicClassifierTest {
    @Test fun selectedL1sRunOneCombinedL2Pass() = runTest {
        val claim = AtomicClaimEntity("walk", "message", null, null,
            "오늘 더워서 산책했다.", "오늘 더워서 산책했다.", "산책", "[\"WEATHER\",\"WALK\"]",
            null, "none", 1L)
        val prompts = mutableListOf<String>()
        val result = MemoryTopicClassifier.classify(claim, emptyList(), "gemma.gguf", { prompt ->
            prompts += prompt
            when (prompts.size) {
                1 -> """{"l1":["weather","activity"]}"""
                else -> """{"topics":[{"l1":"weather","l2":"더위"},{"l1":"activity","l2":"산책"}]}"""
            }
        })
        assertEquals(listOf("WEATHER" to "더위", "ACTIVITY" to "산책"),
            result.map { it.l1Key to it.l2Label })
        assertEquals(2, prompts.size)
        assertTrue(prompts[1].contains("\"selected_l1\": [\"weather\",\"activity\"]"))
    }

    @Test fun emptyL1SkipsL2AsSpecifiedByPrompt() = runTest {
        val claim = AtomicClaimEntity("none", "message", null, null,
            "표현", "표현", "임시", "[]", null, "none", 1L)
        var calls = 0
        val result = MemoryTopicClassifier.classify(claim, emptyList(), "gemma.gguf", {
            calls++
            """{"l1":[]}"""
        })
        assertTrue(result.isEmpty())
        assertEquals(1, calls)
    }

    @Test fun foodPurchaseWithLocationHistoryDoesNotBecomeWeather() {
        val claim = AtomicClaimEntity("groceries", "message", null, null,
            "소시지와 치즈를 샀다.", "좋아하는 소시지와 치즈를 샀다고 했어",
            "소시지와 치즈", "[\"LOCATION\"]", null, "none", 1L)
        val prompt = MemoryTopicClassifier.buildL1Prompt(claim, "gemma.gguf")
        assertTrue(prompt.contains("\"history_fields\": [\"LOCATION\"]"))
        assertTrue(prompt.contains("\"text\": \"소시지와 치즈를 샀다.\""))
        assertEquals(listOf("FOOD" to "소시지", "FOOD" to "치즈"),
            MemoryTopicClassifier.parse("""{"topics":[{"l1":"food","l2":"소시지"},{"l1":"food","l2":"치즈"}]}""")
                .map { it.l1Key to it.l2Label })
    }

    @Test fun l2PromptUsesOnlySelectedL1Candidates() {
        val claim = AtomicClaimEntity("groceries", "message", null, null,
            "소시지와 치즈를 샀다.", "좋아하는 소시지와 치즈를 샀다고 했어",
            "소시지와 치즈", "[\"LOCATION\"]", null, "none", 1L)
        val existing = listOf(
            MemoryTopicAssignmentEntity("food", "FOOD", "음식", "치즈", "치즈", 1L),
            MemoryTopicAssignmentEntity("weather", "WEATHER", "날씨", "비", "비", 1L))
        val prompt = MemoryTopicClassifier.buildL2Prompt(claim, listOf("food"), existing.filter { it.l1Key == "FOOD" }, "gemma.gguf")
        assertTrue(prompt.contains("소시지와 치즈를 샀다."))
        assertTrue(prompt.contains("\"existing_l2\": [{\"l1\":\"food\",\"l2\":\"치즈\"}]"))
        assertTrue(!prompt.contains("\"비\""))
    }

    @Test fun coldMemoryNeverReusesUnrelatedFoodTopic() {
        val claim = AtomicClaimEntity("cold", "message", null, null,
            "감기가 오래가고 있다.", "이미 많이 쉬고 있다.", "감기", "[]", null, "current", 1L)
        val prompt = MemoryTopicClassifier.buildL1Prompt(claim, "gemma.gguf")
        assertTrue(prompt.contains("\"original_topic\": \"감기\""))
        assertTrue(prompt.contains("\"history_fields\": []"))
        assertTrue(!prompt.contains("굴국밥"))
    }

    @Test fun l1PromptReceivesOnlyPreviouslyCreatedSemanticDomains() {
        val claim = AtomicClaimEntity("new", "message", null, null,
            "새 주제 이야기", "새 주제 이야기", "임시", "[]", null, "none", 1L)
        val existing = listOf(
            MemoryTopicAssignmentEntity("a", "SEMANTIC:반려동물", "반려동물", "고양이", "고양이", 1L),
            MemoryTopicAssignmentEntity("b", "FOOD", "음식", "빵", "빵", 1L))
        val prompt = MemoryTopicClassifier.buildL1Prompt(claim, "gemma.gguf", existing)
        assertTrue(prompt.contains("\"additional_l1\": [\"반려동물\"]"))
        assertTrue(!prompt.contains("\"additional_l1\": [\"음식\""))
    }

    @Test fun promptPassesActualFieldsAndOriginalTopicForBusyWalkingMemory() {
        val claim = AtomicClaimEntity("busy", "message", null, null,
            "요즘 취업 준비 때문에 바빠서 산책을 못하고 있다.",
            "요즘 취준 때문에 바빠서 산책을 못하고 있네", "바쁨", "[]", null, "current", 1L)
        val prompt = MemoryTopicClassifier.buildL1Prompt(claim, "gemma.gguf")
        assertTrue(prompt.contains("\"original_topic\": \"바쁨\""))
        assertTrue(prompt.contains("\"history_fields\": []"))
        assertEquals(listOf("work"), MemoryTopicClassifier.parseL1("""{"l1":["work"]}"""))
    }

    @Test fun oneMemoryCanLinkToWeatherAndActivity() {
        val result = MemoryTopicClassifier.parse(
            """{"topics":[{"l1":"weather","l2":"더움"},{"l1":"walk","l2":"산책하기"}]}"""
        )
        assertEquals(listOf("WEATHER" to "더위", "ACTIVITY" to "산책"),
            result.map { it.l1Key to it.l2Label })
    }

    @Test fun invalidTopicNamesIdentifyTheOffendingPair() {
        val same = runCatching {
            MemoryTopicClassifier.parse("""{"topics":[{"l1":"weather","l2":"weather"}]}""")
        }.exceptionOrNull()
        assertTrue(same?.message.orEmpty().contains("l1='weather', l2='weather'"))

        val missing = runCatching {
            MemoryTopicClassifier.parse("""{"topics":[{"l1":"food","l2":""}]}""")
        }.exceptionOrNull()
        assertTrue(missing?.message.orEmpty().contains("l1='food', l2=''"))
    }

    @Test fun feelingIsRemovedAndExistingTopicIsReused() {
        val existing = listOf(MemoryTopicAssignmentEntity("old", "RELATIONSHIP", "관계", "가족", "가족", 1L))
        val result = MemoryTopicClassifier.parse(
            """{"topics":[{"l1":"feeling","l2":"힘듦"},{"l1":"relationship","l2":"가족"}]}""",
            existing
        )
        assertEquals(1, result.size)
        assertEquals("RELATIONSHIP", result.single().l1Key)
        assertEquals("가족", result.single().l2Label)
        assertTrue(runCatching { MemoryTopicClassifier.parse("""{"topics":[{"l1":"feeling","l2":"힘듦"}]}""") }.isFailure)
    }
}
