package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.prompt.HistoryResponsePromptBuilder
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryResponsePromptBuilderTest {
    @Test
    fun switchesPromptByRequestType() {
        assertTrue(HistoryResponsePromptBuilder.build(HistoryRequestType.RETRIEVE, "노래 뭐였지?").orEmpty().contains("RETRIEVE"))
        assertTrue(HistoryResponsePromptBuilder.build(HistoryRequestType.CONVERSATION, "좋았어").orEmpty().contains("CONVERSATION"))
        assertTrue(HistoryResponsePromptBuilder.build(HistoryRequestType.SUMMARIZE, "요약해줘").orEmpty().contains("SUMMARIZE"))
    }

    @Test
    fun deterministicRequestTypesDoNotBuildGenerationPrompt() {
        assertNull(HistoryResponsePromptBuilder.build(HistoryRequestType.EXISTS, "기록 있어?"))
        assertNull(HistoryResponsePromptBuilder.build(HistoryRequestType.AGGREGATE, "총 거리는?"))
    }

    @Test
    fun rendersCurrentQueryInFinalInstructionWithoutLeavingPlaceholder() {
        val query = "지난주 화요일에 들은 음악 뭐였지?"
        val prompt = HistoryResponsePromptBuilder.build(HistoryRequestType.RETRIEVE, query).orEmpty()

        assertTrue(prompt.contains("\"$query\"에 대한 답을 [RESOLVED ANSWER]에서"))
        assertTrue(prompt.trimEnd().endsWith("후보만 있다면 특정 기록의 답으로 단정하지 마세요."))
        assertFalse(prompt.contains("{{USER_QUERY}}"))
        assertTrue(HistoryResponsePromptBuilder.build(HistoryRequestType.SUMMARIZE, query).orEmpty()
            .contains("[SUMMARY INPUT]에 제공된 기록만 요약하세요."))
    }

    @Test
    fun summarizeUsesDedicatedEvidenceSection() {
        val section = HistoryResponsePromptBuilder.evidenceSection(HistoryRequestType.SUMMARIZE, "records")
        assertTrue(section.startsWith("[SUMMARY INPUT]"))
    }

    @Test
    fun multipleFieldLookupUsesItsOwnPromptWithoutChangingOrdinaryRetrieve() {
        val query = "지난주 화요일에 들은 음악 뭐였지?"
        val multiple = HistoryResponsePromptBuilder.build(
            HistoryRequestType.RETRIEVE, query, multipleFieldRecords = true
        ).orEmpty()
        val ordinary = HistoryResponsePromptBuilder.build(HistoryRequestType.RETRIEVE, query).orEmpty()

        assertTrue(multiple.contains("[RESPONSE TASK: MULTI-RECORD FIELD LOOKUP]"))
        assertTrue(multiple.contains("[RESOLVED ANSWER — MATCHED HISTORIES]"))
        assertTrue(multiple.contains(query))
        assertFalse(multiple.contains("{{USER_QUERY}}"))
        assertTrue(ordinary.contains("[RESPONSE TASK: RETRIEVE]"))
        assertFalse(ordinary.contains("MULTI-RECORD FIELD LOOKUP"))
    }
}
