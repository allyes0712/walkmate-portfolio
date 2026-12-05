package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.domain.FieldRecordRouting

import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.memory.extraction.MediaFeedbackRecovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFeedbackRecoveryTest {
    @Test fun restoresMissedSongEvaluationAsMediaFieldRecord() {
        val claims = MediaFeedbackRecovery.recover(
            "그노래 진짜 좋더라 햇살 아래서 춤추는 느낌이야", emptyList())
        val claim = claims.single()
        assertEquals(listOf("MEDIA"), claim.historyFields)
        assertEquals("none", claim.profileType)
        assertEquals("긍정적 평가", claim.fieldValues["MEDIA"])
        assertTrue(FieldRecordRouting.keepsAtomicMemory(claim))
    }

    @Test fun addsMediaFieldToExtractedPreferenceWithoutDuplicatingIt() {
        val extracted = ExtractedAtomicClaim("노래를 좋아한다", "그노래 진짜 좋아!", "음악",
            emptyList(), "positive", null, profileType = "preference")
        val claims = MediaFeedbackRecovery.recover("그노래 진짜 좋아!", listOf(extracted))
        assertEquals(1, claims.size)
        assertEquals(listOf("MEDIA"), claims.single().historyFields)
        assertTrue(FieldRecordRouting.keepsAtomicMemory(claims.single()))
    }

    @Test fun musicQuestionDoesNotBecomeFeedback() {
        assertFalse(MediaFeedbackRecovery.isDirectFeedback("최근 많이 들은 음악?"))
        assertTrue(MediaFeedbackRecovery.recover("최근 많이 들은 음악?", emptyList()).isEmpty())
    }
}
