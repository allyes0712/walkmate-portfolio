package com.example.chatagent.feature.history.presentation.components

import java.util.Calendar
import java.util.TimeZone

internal fun isRecordOnSelectedDate(
    recordTimestamp: Long,
    selectedDateMillis: Long,
    recordTimeZone: TimeZone = TimeZone.getDefault()
): Boolean {
    val selected = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = selectedDateMillis
    }
    val record = Calendar.getInstance(recordTimeZone).apply {
        timeInMillis = recordTimestamp
    }
    return selected.get(Calendar.YEAR) == record.get(Calendar.YEAR) &&
        selected.get(Calendar.MONTH) == record.get(Calendar.MONTH) &&
        selected.get(Calendar.DAY_OF_MONTH) == record.get(Calendar.DAY_OF_MONTH)
}
