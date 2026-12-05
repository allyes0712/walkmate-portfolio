package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.condition.MediaEvidenceOverlapMatcher
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaEvidenceOverlapMatcherTest {
    @Test fun titleTokenOverlapsEvenWhenRecordedTitleHasVersionSuffix() {
        assertTrue(MediaEvidenceOverlapMatcher.matches("odd들으면서", HistoryItem(mediaTitle = "Odd (Live)")))
        assertFalse(MediaEvidenceOverlapMatcher.matches("odd들으면서", HistoryItem(mediaTitle = "Oddity (Live)")))
    }

    @Test fun fullTitleInsideLongerEvidenceIsRecognizedWithoutMatchingWordFragments() {
        assertTrue(MediaEvidenceOverlapMatcher.containsCompleteName("odd들으면서", "Odd"))
        assertTrue(MediaEvidenceOverlapMatcher.containsCompleteName("oddity 말고 Odd 들으면서", "Odd"))
        assertFalse(MediaEvidenceOverlapMatcher.containsCompleteName("oddity 들으면서", "Odd"))
        assertFalse(MediaEvidenceOverlapMatcher.containsCompleteName("shoddy", "Odd"))
        assertFalse(MediaEvidenceOverlapMatcher.containsCompleteName("I 들으면서", "I"))
    }
}
