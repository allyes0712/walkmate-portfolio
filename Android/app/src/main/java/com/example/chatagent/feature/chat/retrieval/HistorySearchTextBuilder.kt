package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.history.domain.HistoryItem

data class HistorySearchText(
    val whole: String,
    val location: String?,
    val note: String?,
    val weather: String?,
    val media: String?
)

/** History 원본 필드를 LLM 없이 결정적으로 검색 텍스트로 변환한다. */
object HistorySearchTextBuilder {
    fun build(item: HistoryItem): HistorySearchText {
        val location = item.locationAddress.clean()
        val note = item.searchableNote.clean()
        val weather = item.weatherSummary.clean()
        val tracks = item.playlist.mapNotNull { track ->
            val title = track.title.clean().takeUnless { it == "재생 중인 미디어 없음" }
            val artist = track.artist.clean()
            val album = track.album.clean()
            listOfNotNull(artist, title, album).takeIf { it.isNotEmpty() }?.joinToString(" ")
        }.toMutableList()
        if (tracks.isEmpty()) {
            listOfNotNull(item.mediaArtist.clean(), item.mediaTitle.clean(), item.mediaAppName.clean())
                .takeIf { it.isNotEmpty() }?.joinToString(" ")?.let(tracks::add)
        }
        val media = tracks.takeIf { it.isNotEmpty() }?.joinToString(". ")
        val parts = buildList {
            location?.let { add("장소: $it") }
            note?.let { add("기록: $it") }
            weather?.let { add("날씨: $it") }
            media?.let { add("음악: $it") }
        }
        return HistorySearchText(parts.joinToString(". "), location, note, weather, media)
    }

    private fun String.clean(): String? = trim()
        .takeIf { it.isNotBlank() }
        ?.replace(Regex("[\\u0000-\\u001f]+"), " ")
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
}
