package com.example.chatagent.feature.history

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.components.buildHistoryDayPreviews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Calendar

class HistoryPhotoFeedTest {
    @Test fun linkedGalleryPhotoIsShownOnTheRecordDay() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val uri = "content://photos/chat/1"
        val record = HistoryItem(timestamp = now, linkedPhotoUris = listOf(uri))
        assertEquals(uri, buildHistoryDayPreviews(listOf(record), now).single { it.dayOfMonth == 14 }.imageSource)
    }

    @Test
    fun `calendar includes every day of the month in date order`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val yesterday = localTime(2026, Calendar.SEPTEMBER, 13, 12)

        val days = buildHistoryDayPreviews(
            records = listOf(HistoryItem(timestamp = yesterday)),
            nowMillis = now
        )

        assertEquals(30, days.size)
        assertEquals(1, days.first().dayOfMonth)
        assertEquals(30, days.last().dayOfMonth)
        assertNull(days.first().imageSource)
        assertNull(days[12].imageSource)
        assertEquals(1, days[12].records.size)
    }

    @Test
    fun `calendar keeps complete months across a month boundary`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val record = HistoryItem(timestamp = localTime(2026, Calendar.AUGUST, 31, 12))

        val days = buildHistoryDayPreviews(listOf(record), now)

        assertEquals(61, days.size)
        assertEquals(1, days.first().dayOfMonth)
        assertEquals(8, days.first().month)
        assertEquals(31, days[30].dayOfMonth)
        assertEquals(1, days[30].records.size)
        assertEquals(1, days[31].dayOfMonth)
        assertEquals(9, days[31].month)
    }

    @Test
    fun `photo wins over album artwork for the representative day image`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val photo = File.createTempFile("history-feed-", ".jpg")
        try {
            val records = listOf(
                HistoryItem(
                    timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 17),
                    playlist = listOf(
                        CapturedMedia(title = "곡", artworkUrl = "https://example.com/art.jpg")
                    )
                ),
                HistoryItem(
                    timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 9),
                    photoPath = photo.absolutePath
                )
            )

            val today = buildHistoryDayPreviews(records, now).first { it.dayOfMonth == 14 }

            assertEquals(photo.absolutePath, today.imageSource)
            assertEquals(2, today.records.size)
        } finally {
            photo.delete()
        }
    }

    @Test
    fun `album artwork is used when the day has no photo`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val artwork = "https://example.com/art.jpg"
        val record = HistoryItem(
            timestamp = now,
            playlist = listOf(CapturedMedia(title = "곡", artworkUrl = artwork))
        )

        assertEquals(
            artwork,
            buildHistoryDayPreviews(listOf(record), now).first { it.dayOfMonth == 14 }.imageSource
        )
    }

    @Test
    fun `all records for one day are retained in newest first order`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val older = HistoryItem(timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 8))
        val newer = HistoryItem(timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 17))

        val dayRecords = buildHistoryDayPreviews(listOf(older, newer), now)
            .first { it.dayOfMonth == 14 }.records

        assertEquals(listOf(newer.id, older.id), dayRecords.map { it.id })
    }

    @Test
    fun `paw placeholder appears only when records exist without an image candidate`() {
        val now = localTime(2026, Calendar.SEPTEMBER, 14, 18)
        val ordinary = HistoryItem(timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 17))
        val artwork = HistoryItem(
            timestamp = localTime(2026, Calendar.SEPTEMBER, 14, 8),
            playlist = listOf(CapturedMedia(title = "곡", artworkUrl = "https://example.com/art.jpg"))
        )

        val ordinaryDay = buildHistoryDayPreviews(listOf(ordinary), now)
            .first { it.dayOfMonth == 14 }
        val artworkDay = buildHistoryDayPreviews(listOf(ordinary, artwork), now)
            .first { it.dayOfMonth == 14 }
        val emptyDay = buildHistoryDayPreviews(emptyList(), now).first()

        assertEquals(true, ordinaryDay.showPawPlaceholder)
        assertEquals(false, artworkDay.showPawPlaceholder)
        assertEquals(false, emptyDay.showPawPlaceholder)
    }

    private fun localTime(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, 0)
        }.timeInMillis
}
