package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.context.ContextSwitchDetector
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ContextSwitchDetectorTest {
    private val h1 = HistoryItem(
        id = "H1",
        locationAddress = "봉천동",
        playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
    )
    private val h5 = HistoryItem(
        id = "H5",
        locationAddress = "성수동",
        playlist = listOf(CapturedMedia(title = "Wonderwall", artist = "Oasis"))
    )

    @Test
    fun keepsActiveForUnqualifiedFollowUp() {
        assertEquals(
            ContextSwitchDetector.Decision.KEEP_ACTIVE,
            ContextSwitchDetector.detect("그날은 생각보다 괜찮았어", listOf(h1, h5), listOf("H1"))
        )
    }

    @Test
    fun reevaluatesWhenStructuredSearchFindsDifferentHistory() {
        assertEquals(
            ContextSwitchDetector.Decision.REEVALUATE,
            ContextSwitchDetector.detect("성수에서 Wonderwall 들었던 날", listOf(h1, h5), listOf("H1"), listOf("H5"))
        )
    }

    @Test
    fun clearsOnExplicitEscape() {
        assertEquals(
            ContextSwitchDetector.Decision.CLEAR,
            ContextSwitchDetector.detect("그 얘기 말고 전체 기록을 보자", listOf(h1, h5), listOf("H1"))
        )
    }
}
