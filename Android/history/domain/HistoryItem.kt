package com.example.chatagent.feature.history.domain

import com.example.chatagent.capability.music.CapturedMedia
import com.google.android.gms.maps.model.LatLng
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** Timing captured with a route point. Legacy points legitimately have no timing entry. */
data class RoutePointTiming(
    val recordedAtEpochMs: Long,
    val elapsedRealtimeMs: Long,
    val speedMps: Float? = null,
    val accuracyMeters: Float? = null
)

data class RouteSubRoute(
    val speedRegime: String,
    val startPosition: Double,
    val endPosition: Double,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val windowCount: Int,
    val sparseWindowCount: Int,
    val classificationSource: String = "timestamp_window_kde"
)

data class HistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val locationAddress: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val mediaTitle: String = "",
    val mediaArtist: String = "",
    val mediaAppName: String = "",
    val isMediaPlaying: Boolean = false,
    val playlist: List<CapturedMedia> = emptyList(),
    val note: String = "",
    val photoPath: String? = null,
    val themeMapJson: String? = null,
    val accentColorHex: String? = null,
    val colorFindTargetHex: String? = null,
    val colorFindMatched: Boolean? = null,
    val routePoints: List<LatLng> = emptyList(),
    val routePointTimings: List<RoutePointTiming?> = emptyList(),
    val subRoutes: List<RouteSubRoute> = emptyList(),
    val routeMemos: List<RouteMemo> = emptyList(),
    val walkDistanceMeters: Float = 0f,
    val walkDurationSeconds: Long = 0L,
    val walkStepCount: Long? = null,
    val isWalkRecord: Boolean = false,
    val weather: String? = null,
    val temperature: Float? = null,
    val humidity: Float? = null,
    /** 사용자가 이 기록에 직접 연결한 갤러리 사진. 산책 대표 사진도 별도로 유지한다. */
    val linkedPhotoUris: List<String> = emptyList()
) {
    /** Route observations participate in the existing note/route search projection. */
    val searchableNote: String
        get() = (listOf(note) + routeMemos.map { it.text }).filter { it.isNotBlank() }.joinToString("\n")

    val weatherEmoji: String
        get() = when (weather) {
            "맑음" -> "☀️"
            "구름많음" -> "⛅"
            "흐림" -> "☁️"
            "비" -> "🌧️"
            "눈" -> "❄️"
            else -> if (temperature != null) "🌡️" else ""
        }

    val temperatureFormatted: String
        get() = if (temperature != null) String.format(java.util.Locale.US, "%.1f°C", temperature) else ""

    val humidityFormatted: String
        get() = humidity?.let { "습도 ${kotlin.math.round(it).toInt()}%" }.orEmpty()

    /** True only when the record contains media metadata worth showing in History UI. */
    val hasRecordedMedia: Boolean
        get() = playlist.any { media ->
            (media.title.isNotBlank() && media.title != "재생 중인 미디어 없음") ||
                media.artist.isNotBlank()
        } ||
            (mediaTitle.isNotBlank() && mediaTitle != "재생 중인 미디어 없음") ||
            mediaArtist.isNotBlank()

    val weatherSummary: String
        get() {
            val emoji = weatherEmoji
            val cond = weather ?: ""
            val temp = temperatureFormatted
            val humidityText = humidityFormatted
            return buildString {
                if (emoji.isNotBlank()) append("$emoji ")
                if (cond.isNotBlank()) append(cond)
                if (temp.isNotBlank()) {
                    if (cond.isNotBlank()) append(" ")
                    append(temp)
                }
                if (humidityText.isNotBlank()) {
                    if (cond.isNotBlank() || temp.isNotBlank()) append(" • ")
                    append(humidityText)
                }
            }.trim()
        }
}

/**
 * 산책 카드에 노출할 대표곡을 고른다.
 * 가장 많이 재생된 곡을 우선하고, 동률이면 산책 중 먼저 기록된 곡을 유지한다.
 */
fun List<CapturedMedia>.representativeTrack(): CapturedMedia? {
    var representative = firstOrNull() ?: return null
    for (track in drop(1)) {
        if (track.playCount.coerceAtLeast(1) > representative.playCount.coerceAtLeast(1)) {
            representative = track
        }
    }
    return representative
}

/** 산책 플레이리스트의 대표곡을 History의 대표 미디어 필드에도 반영한다. */
fun HistoryItem.withPlaylistRepresentativeMedia(): HistoryItem {
    if (!isWalkRecord) return this
    val representative = playlist.representativeTrack() ?: return this
    return copy(
        mediaTitle = representative.title,
        mediaArtist = representative.artist,
        mediaAppName = representative.appName,
        isMediaPlaying = representative.isPlaying
    )
}

/** 같은 곡은 갱신하고 새로운 곡은 플레이리스트에 추가한다. */
fun HistoryItem.withRecapturedPlaylistMedia(
    capturedMedia: CapturedMedia,
    enrichedMedia: CapturedMedia
): HistoryItem {
    val index = playlist.indexOfFirst { saved ->
        normalizeMediaIdentity(saved.title) == normalizeMediaIdentity(capturedMedia.title) &&
            normalizeMediaIdentity(saved.artist) == normalizeMediaIdentity(capturedMedia.artist)
    }
    val replacement = enrichedMedia.copy(
        walkPlayPositions = playlist.getOrNull(index)?.walkPlayPositions.orEmpty(),
        playCount = if (index >= 0) playlist[index].playCount.coerceAtLeast(1) else 1
    )
    val updatedPlaylist = playlist.toMutableList().apply {
        if (index < 0) add(replacement)
        else this[index] = replacement
    }
    return copy(
        playlist = updatedPlaylist,
        mediaTitle = replacement.title,
        mediaArtist = replacement.artist,
        mediaAppName = replacement.appName,
        isMediaPlaying = replacement.isPlaying
    ).withPlaylistRepresentativeMedia()
}

private fun normalizeMediaIdentity(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
