package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.HistorySearchText
import com.example.chatagent.feature.chat.retrieval.condition.FieldEvidenceOverlapMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldEvidenceOverlapMatcherTest {
    private val text = HistorySearchText(
        whole = "장소: 성수동. 기록: 밤에 야시장에 들렀다",
        location = "성수동",
        note = "밤에 야시장에 들렀다",
        weather = null,
        media = null
    )

    @Test fun comparesOnlyTheExtractedFieldWithItsOwnHistoryText() {
        assertTrue(FieldEvidenceOverlapMatcher.matches("NOTE", "야시장 간 날", text))
        assertTrue(FieldEvidenceOverlapMatcher.matches("LOCATION", "성수", text))
        assertFalse(FieldEvidenceOverlapMatcher.matches("LOCATION", "야시장", text))
        assertFalse(FieldEvidenceOverlapMatcher.matches("NOTE", "성수", text))
    }

    @Test fun englishWordFragmentIsNotAnIntersection() {
        val text = HistorySearchText("", null, "Oddity를 들었다", null, null)
        assertFalse(FieldEvidenceOverlapMatcher.matches("NOTE", "Odd", text))
    }
}
