package com.example.chatagent.feature.walking.application

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.walking.domain.DailyFindColor
import com.example.chatagent.feature.walking.domain.PhotoColorMatch
import com.example.colorfind.ColorFindEvidence
import com.example.colorfind.TodayColorFindCompletion
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A completed walk with a matching photo counts only for its local calendar day and target color. */
internal fun wasTodayColorFound(
    color: DailyFindColor?,
    records: List<HistoryItem>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Boolean {
    return TodayColorFindCompletion.wasFound(
        color?.hex,
        records.map { record ->
            ColorFindEvidence(
                timestampMillis = record.timestamp,
                targetHex = record.colorFindTargetHex,
                matched = record.colorFindMatched,
                hasPhoto = !record.photoPath.isNullOrBlank(),
                eligible = record.isWalkRecord
            )
        },
        today,
        zone
    )
}

/** Returns the result of today's saved walk photo when the target was not found. */
internal fun todayColorPhotoResult(
    color: DailyFindColor?,
    records: List<HistoryItem>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Boolean? {
    val target = color?.hex ?: return null
    val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return records.asSequence()
        .filter { it.isWalkRecord && !it.photoPath.isNullOrBlank() && it.timestamp in start until end }
        .filter { it.colorFindTargetHex.equals(target, ignoreCase = true) }
        .mapNotNull { it.colorFindMatched }
        .firstOrNull()
}

/** Check unclassified photos and revalidate saved successes with the current matching policy. */
internal suspend fun reconcileTodayColorPhotos(
    color: DailyFindColor,
    repository: HistoryRepository,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
) {
    todayColorPhotosToCheck(repository.records.value, color, today, zone).forEach { record ->
        val path = record.photoPath ?: return@forEach
        val matched = withContext(Dispatchers.IO) { PhotoColorMatch.matches(path, color.hex) }
            ?: return@forEach
        if (record.colorFindTargetHex.equals(color.hex, ignoreCase = true) &&
            record.colorFindMatched == matched) return@forEach
        repository.updateRecord(record.id) { latest ->
            if (latest.photoPath == path && latest.colorFindTargetHex == record.colorFindTargetHex &&
                latest.colorFindMatched == record.colorFindMatched) {
                latest.copy(colorFindTargetHex = color.hex, colorFindMatched = matched)
            } else latest
        }
    }
}

internal fun todayColorPhotosToCheck(
    records: List<HistoryItem>,
    color: DailyFindColor,
    today: LocalDate,
    zone: ZoneId
): List<HistoryItem> {
    val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return records.filter { record ->
        record.isWalkRecord && record.timestamp in start until end &&
            !record.photoPath.isNullOrBlank() &&
            ((record.colorFindTargetHex.isNullOrBlank() && record.colorFindMatched == null) ||
                (record.colorFindTargetHex.equals(color.hex, ignoreCase = true) && record.colorFindMatched == true))
    }
}
