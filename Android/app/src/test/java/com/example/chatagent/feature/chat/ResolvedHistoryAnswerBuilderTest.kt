package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.prompt.ResolvedHistoryAnswerBuilder
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class ResolvedHistoryAnswerBuilderTest {
    private val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)
        .parse("2026-09-05 19:04")!!.time

    @Test
    fun usesOnlyRecordedValuesForRequestedFields() {
        val history = HistoryItem(
            id = "H1",
            timestamp = timestamp,
            locationAddress = "봉천동 A",
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu")),
            weather = "맑음",
            temperature = 25.6f,
            isWalkRecord = true,
            walkDistanceMeters = 400f,
            walkDurationSeconds = 660L
        )

        val answer = ResolvedHistoryAnswerBuilder.build(
            history,
            listOf("date", "time", "location", "media", "weather", "distance", "duration", "media")
        ).orEmpty()

        assertTrue(answer.contains("history_id: H1"))
        assertTrue(answer.contains("DATE: 2026-09-05"))
        assertTrue(answer.contains("TIME: 19:04"))
        assertTrue(answer.contains("LOCATION: 봉천동 A"))
        assertTrue(answer.contains("MEDIA: King Gnu - 白日"))
        assertTrue(answer.contains("WEATHER: "))
        assertTrue(answer.contains("맑음"))
        assertTrue(answer.contains("DISTANCE: 0.40 km"))
        assertTrue(answer.contains("DURATION: 11분 0초"))
        assertEquals(1, Regex("MEDIA:").findAll(answer).count())
    }

    @Test
    fun missingFieldsAreNotInvented() {
        val history = HistoryItem(
            id = "H2",
            timestamp = timestamp,
            mediaTitle = "재생 중인 미디어 없음",
            playlist = listOf(CapturedMedia(title = "오디오 재생 중 (알림 권한 필요)"))
        )
        val answer = ResolvedHistoryAnswerBuilder.build(history, listOf("media", "weather", "distance")).orEmpty()

        assertTrue(answer.contains("MEDIA: 기록에 없음"))
        assertTrue(answer.contains("WEATHER: 기록에 없음"))
        assertTrue(answer.contains("DISTANCE: 기록에 없음"))
        assertFalse(answer.contains("King Gnu"))
    }

    @Test
    fun candidateOrUnsupportedOutputHasNoResolvedAnswer() {
        assertNull(ResolvedHistoryAnswerBuilder.build(null, listOf("media")))
        assertNull(ResolvedHistoryAnswerBuilder.build(HistoryItem(id = "H1"), listOf("record")))
    }

    @Test
    fun confirmedCatVisitDateQuestionUsesRecordedDateWhenOutputWasMissed() {
        val history = HistoryItem(id = "cat-visit", timestamp = timestamp, note = "고양이 보러 감")

        val answer = ResolvedHistoryAnswerBuilder.buildConfirmedAnswer(
            history, emptyList(), "고양이 보러간날 언제야"
        ).orEmpty()

        assertTrue(answer.contains("날짜: 2026-09-05"))
        assertFalse(answer.contains("언제쯤"))
    }

    @Test
    fun directAndMultipleAnswersExposeOnlyRequestedFields() {
        val first = HistoryItem(id = "H1", timestamp = timestamp,
            playlist = listOf(CapturedMedia(title = "白日", artist = "King Gnu")), note = "비공개 메모")
        val second = HistoryItem(id = "H2", timestamp = timestamp - 60_000L,
            playlist = listOf(CapturedMedia(title = "Wonderwall", artist = "Oasis")))

        val direct = ResolvedHistoryAnswerBuilder.buildDirectAnswer(first, listOf("media")).orEmpty()
        assertTrue(direct.contains("King Gnu - 白日"))
        assertFalse(direct.contains("비공개 메모"))

        val multiple = ResolvedHistoryAnswerBuilder.buildMultiple(listOf(first, second), listOf("media")).orEmpty()
        assertTrue(multiple.contains("matched_count: 2"))
        assertTrue(multiple.contains("King Gnu - 白日"))
        assertTrue(multiple.contains("Oasis - Wonderwall"))
        assertFalse(multiple.contains("비공개 메모"))
        assertNull(ResolvedHistoryAnswerBuilder.buildMultiple(listOf(first), listOf("media")))
        assertNull(ResolvedHistoryAnswerBuilder.buildMultiple(List(5) { first.copy(id = "H$it") }, listOf("media")))
        assertFalse(ResolvedHistoryAnswerBuilder.supportsAll(listOf("media", "record")))
    }
}
