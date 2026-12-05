package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.prompt.HistoryPromptContextBuilder
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPromptContextBuilderTest {
    @Test fun conversationOnlySerializesExtractorFieldsWithoutDuplicateMemories() {
        val records = listOf(HistoryItem(id = "h", locationAddress = "서울숲", weather = "맑음",
            temperature = 20f, note = "고양이를 봤다", isWalkRecord = true, walkDistanceMeters = 1234f))
        val scope = ConversationContext(activeHistoryIds = listOf("h"))
        assertTrue(HistoryPromptContextBuilder.build(records, "고양이", scope, extractedFields = emptySet()) == null)
        val weather = HistoryPromptContextBuilder.build(records, "날씨", scope, extractedFields = setOf("WEATHER"))!!
        assertTrue(weather.contains("20.0°C"))
        assertFalse(weather.contains("서울숲"))
        assertFalse(weather.contains("time:"))
        assertFalse(weather.contains("distance:"))
        assertFalse(weather.contains("고양이를 봤다"))
        assertFalse(weather.contains("HISTORY SUMMARY"))
        assertFalse(weather.contains("RELEVANT MEMORY"))
    }

    @Test
    fun build_returnsNullForEmptyHistory() {
        assertTrue(HistoryPromptContextBuilder.build(emptyList(), "최근 기록") == null)
    }

    @Test
    fun build_includesUsefulFieldsButNotPrivateRawData() {
        val context = HistoryPromptContextBuilder.build(
            records = listOf(
                HistoryItem(
                    timestamp = 1_700_000_000_000L,
                    locationAddress = "서울숲",
                    note = "고양이를 만남",
                    photoPath = "/private/photo.jpg",
                    themeMapJson = "{secret-style}",
                    walkDistanceMeters = 2_350f,
                    walkDurationSeconds = 1_800L,
                    isWalkRecord = true,
                    weather = "맑음",
                    temperature = 23.4f,
                    humidity = 58f
                )
            ),
            query = "서울숲 산책"
        )

        assertNotNull(context)
        assertTrue(context!!.contains("서울숲"))
        assertTrue(context.contains("고양이를 만남"))
        assertTrue(context.contains("2.4km"))
        assertTrue(context.contains("30분"))
        assertTrue(context.contains("photo: 있음"))
        assertTrue(context.contains("condition: 맑음"))
        assertTrue(context.contains("23.4°C"))
        assertTrue(context.contains("58%"))
        assertFalse(context.contains("/private/photo.jpg"))
        assertFalse(context.contains("secret-style"))
    }

    @Test
    fun build_includesConversationContextForActiveAndCandidateRecords() {
        val context = HistoryPromptContextBuilder.build(
            records = listOf(
                HistoryItem(
                    id = "active",
                    timestamp = 1_700_000_000_000L,
                    locationAddress = "서울 성수동",
                    playlist = listOf(CapturedMedia(title = "Reckoner", artist = "Radiohead"))
                ),
                HistoryItem(
                    id = "candidate",
                    timestamp = 1_700_100_000_000L,
                    locationAddress = "서울숲",
                    note = "저녁 산책"
                )
            ),
            query = "그날 들었던 노래",
            conversationContext = ConversationContext(
                activeHistoryIds = listOf("active"),
                candidateHistoryIds = listOf("candidate"),
                recentKeywords = listOf("성수", "노래")
            )
        )

        assertNotNull(context)
        assertTrue(context!!.contains("[ACTIVE HISTORY]"))
        assertTrue(context.contains("id: active"))
        assertTrue(context.contains("서울 성수동"))
        assertTrue(context.contains("[CANDIDATE HISTORIES]"))
        assertTrue(context.contains("서울숲"))
        assertTrue(context.contains("- 성수"))
    }

    @Test
    fun build_marksMultipleCandidatesAsUnresolvedAndDoesNotPromoteOne() {
        val context = HistoryPromptContextBuilder.build(
            records = listOf(
                HistoryItem(
                    id = "candidate-1",
                    timestamp = 1_700_000_000_000L,
                    locationAddress = "봉천동 A",
                    playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu")),
                    weather = "맑음"
                ),
                HistoryItem(
                    id = "candidate-2",
                    timestamp = 1_700_100_000_000L,
                    locationAddress = "봉천동 B",
                    playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu")),
                    weather = "맑음"
                )
            ),
            query = "King Gnu 들었던 기록",
            conversationContext = ConversationContext(
                candidateHistoryIds = listOf("candidate-1", "candidate-2")
            )
        )

        assertNotNull(context)
        assertTrue(context!!.contains("[ACTIVE HISTORY]\n-"))
        assertTrue(context.contains("[UNRESOLVED HISTORY POLICY]"))
        assertTrue(context.contains("후보 중 하나를 임의로 선택"))
        assertTrue(context.contains("사용자가 후보를 명시적으로 선택하기 전까지 active history를 만들지 마세요"))
        assertTrue(context.contains("id: candidate-1"))
        assertTrue(context.contains("id: candidate-2"))
    }

    @Test
    fun build_instructsMusicWeatherRelationWhenTopicsOverlap() {
        val record = HistoryItem(
            id = "walk-1",
            timestamp = 1_000L,
            mediaTitle = "Reckoner",
            weather = "맑음",
            temperature = 20f
        )
        val result = HistoryPromptContextBuilder.build(
            records = listOf(record),
            query = "어제 저녁에 들은 노래가 날씨랑 잘 어울렸어",
            conversationContext = ConversationContext(
                activeHistoryIds = listOf("walk-1")
            ),
            interpretationHint = "음악과 날씨의 어울림을 평가하는 맥락입니다."
        )

        assertTrue(result!!.contains("음악과 날씨의 어울림"))
        assertTrue(result.contains("[INTERPRETATION HINT]"))
    }

    @Test
    fun build_marksCardSelectionAsUserConfirmedForCurrentQuestion() {
        val record = HistoryItem(
            id = "night-market",
            timestamp = 1_700_000_000_000L,
            note = "야시장에서 닭꼬치를 먹음"
        )

        val result = HistoryPromptContextBuilder.build(
            records = listOf(record),
            query = "야시장 간 날이 언제지?",
            conversationContext = ConversationContext(
                activeHistoryIds = listOf(record.id)
            ),
            userConfirmedHistorySelection = true
        )

        assertTrue(result!!.contains("[USER CONFIRMED HISTORY SELECTION]"))
        assertTrue(result.contains("history_id=night-market"))
        assertTrue(result.contains("선택된 기록이 없다고 답하거나 다른 기록을 다시 찾지 마세요"))
    }
}
