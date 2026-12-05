package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.prompt.HistoryContextPolicy
import org.junit.Assert.*
import org.junit.Test

class HistoryContextPolicyTest {
    @Test fun locationAndHintKeepMultilineInputAndLiteralPlaceholders() {
        val value = "첫 줄\n  둘째 줄 {{LOCATION}} {{HINT}}"
        assertTrue(HistoryContextPolicy.currentLocation(value).contains("\n$value\n"))
        assertTrue(HistoryContextPolicy.interpretationHint(value).contains("\n$value\n"))
        assertFalse(HistoryContextPolicy.currentLocation(value).startsWith(" "))
    }

    @Test fun confirmedSelectionDoesNotEvaluateTemplateLikeUserText() {
        val result = HistoryContextPolicy.confirmedSelection("record", "{{TIME}} ${'$'}time", "2026-09-11 12:00")
        assertTrue(result.contains("history_id=record"))
        assertTrue(result.contains("'{{TIME}} ${'$'}time'"))
        assertTrue(result.endsWith("확정 시각: 2026-09-11 12:00"))
    }
}
