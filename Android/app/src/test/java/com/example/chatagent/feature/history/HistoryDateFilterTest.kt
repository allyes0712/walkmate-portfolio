package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.presentation.components.isRecordOnSelectedDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class HistoryDateFilterTest {
    private val seoul = TimeZone.getTimeZone("Asia/Seoul")

    @Test
    fun `selected UTC calendar date matches record local date`() {
        val selectedDate = utcDate(2026, Calendar.SEPTEMBER, 7)
        val lateNightRecord = seoulDate(2026, Calendar.SEPTEMBER, 7, 23, 59)
        val nextDayRecord = seoulDate(2026, Calendar.SEPTEMBER, 8, 0, 0)

        assertTrue(isRecordOnSelectedDate(lateNightRecord, selectedDate, seoul))
        assertFalse(isRecordOnSelectedDate(nextDayRecord, selectedDate, seoul))
    }

    private fun utcDate(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day)
        }.timeInMillis

    private fun seoulDate(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(seoul).apply {
            clear()
            set(year, month, day, hour, minute)
        }.timeInMillis
}
