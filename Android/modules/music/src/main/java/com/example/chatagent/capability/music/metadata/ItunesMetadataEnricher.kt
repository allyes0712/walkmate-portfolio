package com.example.chatagent.capability.music.metadata

import com.example.chatagent.capability.music.CapturedMedia

object ItunesMetadataEnricher {
    private val repository = ItunesSearchRepository()

    suspend fun enrichOrFallback(media: CapturedMedia): CapturedMedia {
        if (!media.hasMedia || media.title.isBlank() || media.artist.isBlank() ||
            (media.genre.isNotBlank() && media.releaseDate.isNotBlank() && media.previewUrl.isNotBlank())
        ) return media

        // 수정: runCatching 제거
        val supplement = repository.findSupplement(
            media.title,
            media.artist,
            media.durationMs
        ) ?: return media

        return supplementMetadata(media, supplement)
    }

    // 수정: 원본과 식별자는 유지하고 누락된 장르/발매일/미리듣기 URL만 보충한다.
    internal fun supplementMetadata(media: CapturedMedia, supplement: ItunesTrackSupplement): CapturedMedia =
        media.copy(
            genre = media.genre.ifBlank { supplement.genre },
            releaseDate = media.releaseDate.ifBlank { supplement.releaseDate },
            previewUrl = media.previewUrl.ifBlank { supplement.previewUrl }
        )
}
