package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 확정된 단일 History의 원본 필드만 요청 답변으로 제공한다. 후보에는 적용하지 않는다. */
object ResolvedHistoryAnswerBuilder {
    private val supportedFields = setOf("DATE", "TIME", "LOCATION", "WEATHER", "MEDIA", "DISTANCE", "DURATION")
    private val unavailableMediaLabels = setOf("재생 중인 미디어 없음", "오디오 재생 중 (알림 권한 필요)")

    fun supportsAll(outputs: List<String>): Boolean = outputs.isNotEmpty() &&
        outputs.all { it.uppercase(Locale.ROOT) in supportedFields }

    fun buildDirectAnswer(history: HistoryItem, outputs: List<String>, messages: CharacterMessages = CharacterMessages.DEFAULT): String? {
        if (!supportsAll(outputs)) return null
        val facts = fieldValues(history, outputs, messages)
        val whenRecorded = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(Date(history.timestamp))
        return messages.history.fieldAnswer(whenRecorded,
            facts.joinToString(", ") { (field, value) -> "${label(field)}: $value" })
    }

    /** A confirmed card is the source of truth when a clear date question lost its output tag. */
    fun buildConfirmedAnswer(history: HistoryItem, outputs: List<String>, question: String, messages: CharacterMessages = CharacterMessages.DEFAULT): String? {
        if (question.contains("언제") || question.contains("날짜")) {
            val explicitTime = Regex("몇\\s*시|몇\\s*분|시각").containsMatchIn(question)
            val requested = outputs.map { it.uppercase(Locale.ROOT) }
            return buildDirectAnswer(history, if (explicitTime || "TIME" in requested) listOf("DATE", "TIME") else listOf("DATE"), messages)
        }
        return buildDirectAnswer(history, outputs, messages)
    }

    /** 복수 후보 답변에는 요청한 필드와 구분용 시각만 제공한다. */
    fun buildMultiple(records: List<HistoryItem>, outputs: List<String>, messages: CharacterMessages = CharacterMessages.DEFAULT): String? {
        if (records.size !in 2..4 || !supportsAll(outputs)) return null
        return buildString {
            appendLine("[RESOLVED ANSWER — MATCHED HISTORIES]")
            appendLine("matched_count: ${records.size}")
            records.sortedByDescending { it.timestamp }.forEach { record ->
                appendLine("history_id: ${record.id}")
                appendLine("recorded_at: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(Date(record.timestamp))}")
                fieldValues(record, outputs, messages).forEach { (field, value) -> appendLine("$field: $value") }
            }
            append("각 항목은 서로 다른 기록입니다. 기록에 없는 값은 추측하지 마세요.")
        }
    }

    fun build(history: HistoryItem?, outputs: List<String>, messages: CharacterMessages = CharacterMessages.DEFAULT): String? {
        val requested = outputs.map { it.uppercase(Locale.ROOT) }
            .filter { it in supportedFields }
            .distinct()
        if (history == null || requested.isEmpty()) return null

        val values = fieldValues(history, requested, messages).map { (field, value) -> "$field: $value" }
        return buildString {
            append("[RESOLVED ANSWER — CONFIRMED HISTORY ONLY]\n")
            append("history_id: ").append(history.id).append('\n')
            append(values.joinToString("\n"))
        }
    }

    private fun fieldValues(history: HistoryItem, outputs: List<String>, messages: CharacterMessages): List<Pair<String, String>> =
        outputs.map { it.uppercase(Locale.ROOT) }.distinct().map { field ->
            val value = when (field) {
                "DATE" -> SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date(history.timestamp))
                "TIME" -> SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(history.timestamp))
                "LOCATION" -> history.locationAddress.trim().takeIf(String::isNotEmpty)
                "WEATHER" -> history.weatherSummary.takeIf(String::isNotBlank)
                "MEDIA" -> recordedMedia(history)
                "DISTANCE" -> history.takeIf { it.isWalkRecord }
                    ?.let { String.format(Locale.KOREA, "%.2f km", it.walkDistanceMeters / 1000f) }
                "DURATION" -> history.takeIf { it.isWalkRecord }
                    ?.let { "${it.walkDurationSeconds / 60}분 ${it.walkDurationSeconds % 60}초" }
                else -> null
            }
            field to (value ?: messages.history.unavailableField)
        }

    private fun label(field: String): String = when (field) {
        "DATE" -> "날짜"
        "TIME" -> "시간"
        "LOCATION" -> "장소"
        "WEATHER" -> "날씨"
        "MEDIA" -> "음악"
        "DISTANCE" -> "거리"
        "DURATION" -> "산책 시간"
        else -> field
    }

    private fun recordedMedia(history: HistoryItem): String? {
        if (!history.hasRecordedMedia) return null
        val tracks = history.playlist.mapNotNull { media ->
            listOf(media.artist.trim(), media.title.trim())
                .filter { it.isNotEmpty() && it !in unavailableMediaLabels }
                .joinToString(" - ")
                .takeIf(String::isNotBlank)
        }.distinct()
        if (tracks.isNotEmpty()) return tracks.joinToString(", ")
        return listOf(history.mediaArtist.trim(), history.mediaTitle.trim())
            .filter { it.isNotEmpty() && it !in unavailableMediaLabels }
            .joinToString(" - ")
            .takeIf(String::isNotBlank)
    }
}
