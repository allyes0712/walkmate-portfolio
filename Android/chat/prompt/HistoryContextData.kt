package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Selection and safe field formatting only: no model behavior instructions. */
internal object HistoryContextData {
    data class Selection(val active: List<HistoryItem>, val candidates: List<HistoryItem>, val related: List<HistoryItem>)

    fun select(records: List<HistoryItem>, query: String, conversationContext: ConversationContext?): Selection {
        val sorted = records.sortedByDescending { it.timestamp }
        val queryTerms = query.lowercase(Locale.KOREA)
            .split(Regex("[^가-힣a-z0-9]+"))
            .filter { it.length >= 2 }
            .toSet()

        // 오래된 기록이라도 현재 질문과 단어가 겹치면 최근 기록보다 먼저 후보에 넣는다.
        val relevant = if (queryTerms.isEmpty()) {
            emptyList()
        } else {
            sorted.map { item ->
                val searchable = listOf(
                    item.locationAddress,
                    item.note,
                    item.mediaTitle,
                    item.mediaArtist,
                    item.mediaAppName,
                    item.playlist.joinToString(" ") { "${it.title} ${it.artist} ${it.album}" }
                ).joinToString(" ").lowercase(Locale.KOREA)
                item to queryTerms.count { it in searchable }
            }.filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<HistoryItem, Int>> { it.second }
                    .thenByDescending { it.first.timestamp })
                .map { it.first }
        }

        val activeRecords = conversationContext?.activeHistoryIds.orEmpty()
            .mapNotNull { id -> records.firstOrNull { it.id == id } }
        val candidateRecords = conversationContext?.candidateHistoryIds.orEmpty()
            .mapNotNull { id -> records.firstOrNull { it.id == id } }

        val selected = (activeRecords + candidateRecords + relevant + sorted)
            .distinctBy { it.id }
            .take(6)
            .sortedByDescending { it.timestamp }

        return Selection(activeRecords, candidateRecords, selected)
    }

    fun StringBuilder.appendRecordYaml(
        item: HistoryItem,
        dateFormat: SimpleDateFormat,
        indent: String = "",
        fields: Set<String>? = null
    ) {
        fun include(vararg names: String) = fields == null || names.any { it in fields }
        if (fields == null) appendLine("${indent}id: ${clean(item.id)}")
        if (include("DATE", "TIME")) appendLine("${indent}time: ${dateFormat.format(Date(item.timestamp))}")
        if (include("LOCATION") && item.locationAddress.isNotBlank()) appendLine("${indent}location: ${clean(item.locationAddress)}")
        val mediaTrack = item.playlist.firstOrNull { track ->
            (track.title.isNotBlank() && track.title != "재생 중인 미디어 없음") || track.artist.isNotBlank()
        }
        val mediaTitle = mediaTrack?.title?.takeIf { it.isNotBlank() } ?: item.mediaTitle
        val mediaArtist = mediaTrack?.artist?.takeIf { it.isNotBlank() } ?: item.mediaArtist
        if (include("MEDIA") && ((mediaTitle.isNotBlank() && mediaTitle != "재생 중인 미디어 없음") || mediaArtist.isNotBlank())) {
            appendLine("${indent}media:")
            appendLine("${indent}  title: ${clean(mediaTitle)}")
            if (mediaArtist.isNotBlank()) appendLine("${indent}  artist: ${clean(mediaArtist)}")
        }
        if (include("WEATHER") && item.weatherSummary.isNotBlank()) {
            appendLine("${indent}weather:")
            appendLine("${indent}  condition: ${clean(item.weather ?: "")}")
            item.temperature?.let { appendLine("${indent}  temperature: ${String.format(Locale.KOREA, "%.1f°C", it)}") }
            item.humidity?.let { appendLine("${indent}  humidity: ${String.format(Locale.KOREA, "%.0f%%", it)}") }
        }
        if (include("ACTIVITY", "WALK", "DISTANCE", "DURATION", "ROUTE") && item.isWalkRecord) {
            appendLine("${indent}walk:")
            if (include("ACTIVITY", "WALK", "DISTANCE", "ROUTE")) appendLine("${indent}  distance: ${formatDecimal(item.walkDistanceMeters / 1_000.0)}km")
            if (include("ACTIVITY", "WALK", "DURATION")) appendLine("${indent}  duration: ${item.walkDurationSeconds / 60}분")
        }
        if (include("ROUTE") && item.routeMemos.isNotEmpty()) {
            appendLine("${indent}route_location_memos:")
            item.routeMemos.take(5).forEach { memo ->
                appendLine("${indent}  - coordinate: ${memo.coordinateLabel}")
                appendLine("${indent}    memo: ${clean(memo.text)}")
            }
        }
        if (fields == null && item.note.isNotBlank()) {
            appendLine("${indent}note: ${clean(item.note)}")
        }
        if (include("PHOTO") && !item.photoPath.isNullOrBlank()) {
            appendLine("${indent}photo: 있음")
        }
    }

    fun clean(value: String): String = value
        .replace(Regex("[\\r\\n]+"), " ")
        .replace("<|", "＜|")
        .trim()
        .take(180)

    fun formatTracks(item: HistoryItem, limit: Int): String {
        val playlistTracks = item.playlist
            .map { track ->
                listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" - ")
            }
            .filter { it.isNotBlank() && it != "재생 중인 미디어 없음" }
            .take(limit)
        if (playlistTracks.isNotEmpty()) return playlistTracks.joinToString(", ")
        return listOf(item.mediaTitle, item.mediaArtist)
            .filter { it.isNotBlank() && it != "재생 중인 미디어 없음" }
            .joinToString(" - ")
    }

    fun formatDecimal(value: Double): String =
        String.format(Locale.KOREA, "%.1f", value)
}
