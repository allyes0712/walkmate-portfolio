package com.example.chatagent.capability.music

// 수정: 앨범/길이/표시 부제의 추가 수신은 곡 전환으로 취급하지 않는다.
internal data class ArtworkTrackIdentity(val mediaId: String, val title: String, val artist: String) {
    fun matches(other: ArtworkTrackIdentity): Boolean {
        if (mediaId.isNotBlank() && other.mediaId.isNotBlank() && mediaId != other.mediaId) return false
        if (title.isNotBlank() && other.title.isNotBlank()) {
            return title == other.title &&
                (artist.isBlank() || other.artist.isBlank() || artist == other.artist)
        }
        return mediaId.isNotBlank() && mediaId == other.mediaId
    }

    fun merge(other: ArtworkTrackIdentity) = ArtworkTrackIdentity(
        other.mediaId.ifBlank { mediaId }, other.title.ifBlank { title }, other.artist.ifBlank { artist }
    )
}
