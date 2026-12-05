package com.example.chatagent.feature.chat.retrieval

import android.util.Log
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Android Logcat에서는 SearchDebug를 남기고 JVM unit test에서는 안전하게 무시한다. */
object SearchDebugLogger {
    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun d(message: String) {
        runCatching { Log.d("SearchDebug", message) }
    }

    /** Epoch millisecond를 기기 로컬 날짜와 함께 표시해 검색 범위를 바로 확인할 수 있게 한다. */
    fun formatTimestamp(timestamp: Long?): String = timestamp?.let {
        val local = Instant.ofEpochMilli(it)
            .atZone(ZoneId.systemDefault())
            .format(timestampFormatter)
        "$local ($it)"
    } ?: "-"

    fun describeTemporal(query: TemporalQuery): String = buildString {
        append("start=${formatTimestamp(query.hardStartTimestamp)}")
        append(", end=${formatTimestamp(query.hardEndTimestamp)}")
        append(", hours=${query.hourRange ?: "*"}")
        append(", minutes=")
        append(
            query.clockStartMinuteOfDay?.let { start ->
                "$start..${query.clockEndMinuteOfDay ?: start}"
            } ?: "*"
        )
        append(", weekdays=${query.recurringWeekdays.sorted().joinToString(",").ifBlank { "*" }}")
        append(", monthDays=${query.daysOfMonth.sorted().joinToString(",").ifBlank { "*" }}")
        append(", recency=${query.recencyHint}")
        append(", modes=")
        append(query.modeResolutions.joinToString(prefix = "[", postfix = "]") {
            "${it.evidence}:${it.modelMode ?: "-"}->${it.effectiveMode ?: "-"}(${it.scope ?: "-"})"
        })
        append(", conflict=${query.conflict}")
    }
}
