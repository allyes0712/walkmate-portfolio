package com.example.chatagent.capability.music

import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Locale

object MediaCanonicalizer {
    fun id(title: String, artist: String, album: String = ""): String? {
        val key = listOf(artist, title, album)
            .map { it.trim().lowercase(Locale.KOREA).replace(Regex("\\s+"), " ") }
            .joinToString("|")
        return key.takeIf { it.replace("|", "").isNotBlank() }
    }

    fun firstMediaId(item: HistoryItem): String? {
        val track = item.playlist.firstOrNull {
            (it.title.isNotBlank() && it.title != "재생 중인 미디어 없음") || it.artist.isNotBlank()
        }
        return if (track != null) id(track.title, track.artist, track.album)
        else if (item.mediaTitle != "재생 중인 미디어 없음") id(item.mediaTitle, item.mediaArtist, "") else null
    }

    fun allMediaIds(item: HistoryItem): List<String> {
        val playlistIds = item.playlist.mapNotNull { track ->
            if ((track.title.isNotBlank() && track.title != "재생 중인 미디어 없음") || track.artist.isNotBlank()) {
                id(track.title, track.artist, track.album)
            } else null
        }
        val legacyId = if (item.mediaTitle.isNotBlank() && item.mediaTitle != "재생 중인 미디어 없음") {
            id(item.mediaTitle, item.mediaArtist, "")
        } else null
        return (playlistIds + listOfNotNull(legacyId)).distinct()
    }
}
