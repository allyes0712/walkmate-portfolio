package com.example.chatagent.capability.music.metadata.spotify

data class SpotifyTrackInfo(
    val id: String,
    val name: String,
    val artist: String,
    val album: String,
    val popularity: Int?,
    val durationMs: Long
)

data class SpotifyAudioFeatures(
    val energy: Float,
    val valence: Float,
    val danceability: Float,
    val tempo: Float,
    val acousticness: Float,
    val instrumentalness: Float
)

enum class SpotifyAudioFeaturesStatus {
    AVAILABLE,
    UNAVAILABLE
}

data class SpotifyMatchResult(
    val track: SpotifyTrackInfo,
    val audioFeatures: SpotifyAudioFeatures?,
    val audioFeaturesStatus: SpotifyAudioFeaturesStatus,
    val audioFeaturesMessage: String? = null
)

sealed interface SpotifyMatchState {
    data object NotConfigured : SpotifyMatchState
    data object Idle : SpotifyMatchState
    data object Loading : SpotifyMatchState
    data object NotFound : SpotifyMatchState
    data class Matched(val result: SpotifyMatchResult) : SpotifyMatchState
    data class Error(val message: String) : SpotifyMatchState
}
