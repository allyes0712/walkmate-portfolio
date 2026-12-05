package com.example.chatagent.capability.music.metadata

// 수정: 제목/가수/길이는 매칭 전용이며 장르/발매일/미리듣기 URL만 보충한다.
internal data class ItunesTrackMetadata(
    val title: String,
    val artist: String,
    val genre: String,
    val durationMs: Long?,
    val releaseDate: String = "",
    val previewUrl: String = ""
)

data class ItunesTrackSupplement(val genre: String, val releaseDate: String, val previewUrl: String = "")

sealed interface ItunesMetadataState {
    data object Idle : ItunesMetadataState
    data object Loading : ItunesMetadataState
    data object Fallback : ItunesMetadataState
    data class Matched(val supplement: ItunesTrackSupplement) : ItunesMetadataState
}
