package com.example.colorfind

import java.time.LocalDate
import java.time.ZoneId

/** Map each host-app record to this shape; no database schema or UI is required. */
data class ColorFindEvidence(
    val timestampMillis: Long,
    val targetHex: String?,
    val matched: Boolean?,
    val hasPhoto: Boolean,
    val eligible: Boolean = true
)

object TodayColorFindCompletion {
    fun wasFound(
        targetHex: String?,
        evidence: Iterable<ColorFindEvidence>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (targetHex == null) return false
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return evidence.any { item ->
            item.eligible && item.hasPhoto && item.matched == true &&
                item.timestampMillis >= start && item.timestampMillis < end &&
                item.targetHex.equals(targetHex, ignoreCase = true)
        }
    }
}
