package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.LightweightContextUpdater
import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightweightContextUpdaterTest {

    @Test
    fun activatesStrongLocationMatch() {
        val seongsu = HistoryItem(
            id = "seongsu",
            timestamp = 2_000L,
            locationAddress = "서울 성동구 성수동 카페거리",
            playlist = listOf(CapturedMedia(title = "Reckoner", artist = "Radiohead"))
        )
        val hongdae = HistoryItem(
            id = "hongdae",
            timestamp = 3_000L,
            locationAddress = "서울 마포구 홍대입구",
            playlist = listOf(CapturedMedia(title = "Daydreaming", artist = "Radiohead"))
        )

        val result = LightweightContextUpdater.update(
            userMessage = "그날 성수에서 들었던 노래 꽤 좋았어.",
            histories = listOf(hongdae, seongsu)
        )

        assertEquals(listOf("seongsu"), result.context.activeHistoryIds)
        assertTrue(result.context.candidateHistoryIds.none { it == "seongsu" })
        assertEquals("active", result.links.first { it.historyId == "seongsu" }.linkType)
    }

    @Test
    fun keepsCloseMatchesAsCandidatesWhenNoRecordIsClear() {
        val first = HistoryItem(
            id = "first",
            timestamp = 2_000L,
            locationAddress = "서울 성동구",
            note = "카페에서 쉬었다"
        )
        val second = HistoryItem(
            id = "second",
            timestamp = 3_000L,
            locationAddress = "서울 마포구",
            note = "카페에서 쉬었다"
        )

        val result = LightweightContextUpdater.update(
            userMessage = "카페에서 쉬었던 기록 말이야",
            histories = listOf(first, second)
        )

        assertTrue(result.context.activeHistoryIds.isEmpty())
        assertEquals(listOf("second", "first"), result.context.candidateHistoryIds)
        assertEquals(2, result.links.count { it.linkType == "candidate" })
    }

    @Test
    fun manualHistorySelectionOverridesLexicalMatches() {
        val selected = HistoryItem(
            id = "selected",
            locationAddress = "부산 해운대"
        )
        val lexicalMatch = HistoryItem(
            id = "lexical",
            locationAddress = "서울 성수동"
        )

        val result = LightweightContextUpdater.update(
            userMessage = "성수에서 들었던 노래",
            histories = listOf(selected, lexicalMatch),
            previous = ConversationContext(candidateHistoryIds = listOf("lexical")),
            manualHistoryId = "selected"
        )

        assertEquals(listOf("selected"), result.context.activeHistoryIds)
        assertTrue(result.context.candidateHistoryIds.isEmpty())
        assertEquals(1f, result.links.first().confidence)
    }

    @Test
    fun manualHistorySelectionStaysFixedWhenAnotherHistoryMatchesMessage() {
        val selected = HistoryItem(
            id = "selected",
            locationAddress = "부산 해운대"
        )
        val lexicalMatch = HistoryItem(
            id = "lexical",
            locationAddress = "서울 성수동"
        )

        val result = LightweightContextUpdater.update(
            userMessage = "성수동 기록에 대해 알려줘",
            histories = listOf(selected, lexicalMatch),
            previous = ConversationContext(
                activeHistoryIds = listOf("selected"),
                focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED
            ),
            manualHistoryId = "selected"
        )

        assertEquals(listOf("selected"), result.context.activeHistoryIds)
        assertTrue(result.context.candidateHistoryIds.isEmpty())
    }

    @Test
    fun structuredSearchCanSwitchAwayFromPreviouslySelectedHistory() {
        val previouslySelected = HistoryItem(
            id = "latest",
            timestamp = 3_000L,
            note = "최근 기록"
        )
        val searched = HistoryItem(
            id = "cat-day",
            timestamp = 1_000L,
            note = "고양이 만나러 간 날"
        )

        val result = LightweightContextUpdater.update(
            userMessage = "고양이 만나러 간 날 날씨가 어땠더라?",
            histories = listOf(previouslySelected, searched),
            previous = ConversationContext(
                activeHistoryIds = listOf("latest"),
                focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED
            ),
            manualHistoryId = "latest",
            structuredHistoryIds = listOf("cat-day")
        )

        assertEquals(listOf("cat-day"), result.context.activeHistoryIds)
        assertTrue(result.context.candidateHistoryIds.isEmpty())
        assertEquals("cat-day", result.links.single().historyId)
    }

    @Test
    fun usesYesterdayEveningAndMediaAsHistorySignals() {
        val yesterdayEvening = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val old = HistoryItem(
            id = "old",
            timestamp = yesterdayEvening - 3 * 24 * 60 * 60 * 1_000L,
            isWalkRecord = true,
            playlist = listOf(CapturedMedia(title = "다른 노래", artist = "가수"))
        )
        val target = HistoryItem(
            id = "yesterday-evening",
            timestamp = yesterdayEvening,
            isWalkRecord = true,
            playlist = listOf(CapturedMedia(title = "좋은 노래", artist = "가수"))
        )

        val result = LightweightContextUpdater.update(
            userMessage = "어제 저녁에 산책하면서 들은 노래가 날씨랑 잘 어울리더라",
            histories = listOf(old, target),
            structuredHistoryIds = listOf("yesterday-evening")
        )

        assertEquals(listOf("yesterday-evening"), result.context.activeHistoryIds)
        assertTrue("yesterday-evening" !in result.context.candidateHistoryIds)
        assertTrue("어제" in result.context.recentKeywords)
        assertTrue("저녁" in result.context.recentKeywords)
    }

    @Test
    fun keepsMultipleExactArtistMatchesAsCandidatesThenNarrowsByDuration() {
        val h1 = HistoryItem(
            id = "H1",
            timestamp = 2_000L,
            isWalkRecord = true,
            walkDurationSeconds = 11 * 60L,
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
        )
        val h2 = HistoryItem(
            id = "H2",
            timestamp = 1_000L,
            isWalkRecord = true,
            walkDurationSeconds = 4 * 60L,
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
        )

        val ambiguous = LightweightContextUpdater.update(
            userMessage = "King Gnu 들었던 기록",
            histories = listOf(h1, h2)
        )
        assertTrue(ambiguous.context.activeHistoryIds.isEmpty())
        assertEquals(listOf("H1", "H2"), ambiguous.context.candidateHistoryIds)

        val narrowed = LightweightContextUpdater.update(
            userMessage = "11분 정도 걸었던 거",
            histories = listOf(h1, h2),
            previous = ambiguous.context
        )
        assertEquals(listOf("H1"), narrowed.context.activeHistoryIds)
        assertTrue(narrowed.context.candidateHistoryIds.isEmpty())
    }

    @Test
    fun clearsPreviousActiveWhenNewAmbiguousCandidatesAppear() {
        val old = HistoryItem(
            id = "old-active",
            timestamp = 3_000L,
            locationAddress = "성수동",
            playlist = listOf(CapturedMedia(title = "Wonderwall", artist = "Oasis"))
        )
        val first = HistoryItem(
            id = "candidate-1",
            timestamp = 2_000L,
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
        )
        val second = HistoryItem(
            id = "candidate-2",
            timestamp = 1_000L,
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu"))
        )

        val result = LightweightContextUpdater.update(
            userMessage = "King Gnu 들었던 기록",
            histories = listOf(old, first, second),
            previous = ConversationContext(
                activeHistoryIds = listOf("old-active"),
                focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED
            )
        )

        assertTrue(result.context.activeHistoryIds.isEmpty())
        assertTrue("candidate-1" in result.context.candidateHistoryIds)
        assertTrue("candidate-2" in result.context.candidateHistoryIds)
    }

    @Test
    fun hardTemporalEmptyResultDoesNotFallBackToOtherDatesOrPreviousSelection() {
        val previousRecord = HistoryItem(
            id = "previous",
            timestamp = 1_000L,
            isWalkRecord = true,
            note = "산책 기록"
        )
        val unrelatedRecentRecord = HistoryItem(
            id = "unrelated",
            timestamp = 2_000L,
            isWalkRecord = true,
            note = "다른 날 산책 기록"
        )

        val result = LightweightContextUpdater.update(
            userMessage = "사흘 전에 산책한 기록?",
            histories = listOf(previousRecord, unrelatedRecentRecord),
            previous = ConversationContext(
                activeHistoryIds = listOf("previous"),
                focusStatus = com.example.chatagent.feature.chat.context.HistoryFocusStatus.CONFIRMED
            ),
            manualHistoryId = "previous",
            structuredHistoryIds = emptyList(),
            blockUnscopedFallback = true
        )

        assertTrue(result.context.activeHistoryIds.isEmpty())
        assertTrue(result.context.candidateHistoryIds.isEmpty())
        assertTrue(result.links.isEmpty())
        assertEquals(
            com.example.chatagent.feature.chat.context.HistoryFocusStatus.GLOBAL,
            result.context.focusStatus
        )
    }
}
