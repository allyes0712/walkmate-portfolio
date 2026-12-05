package com.example.chatagent.capability.music.analysis

import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.metadata.ItunesMetadataState
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement

/** Owns metadata request identity so a late response cannot update a newer track. */
class MediaMetadataCoordinator(
    private val findSupplement: suspend (String, String, Long?) -> ItunesTrackSupplement?
) {
    var activeTrackKey: String? = null
        private set

    fun begin(media: CurrentMediaInfo, trackKey: String?): MetadataRequestDecision {
        if (trackKey == null || media.title.isBlank() || media.artist.isBlank()) {
            activeTrackKey = null
            return MetadataRequestDecision.Idle
        }
        if (activeTrackKey == trackKey) return MetadataRequestDecision.Unchanged
        activeTrackKey = trackKey
        return MetadataRequestDecision.Lookup
    }

    suspend fun resolve(media: CurrentMediaInfo, trackKey: String): ItunesMetadataState? {
        val match = findSupplement(media.title, media.artist, media.durationMs)
        if (activeTrackKey != trackKey) return null
        return match?.let(ItunesMetadataState::Matched) ?: ItunesMetadataState.Fallback
    }

    fun cancel() { activeTrackKey = null }
}

enum class MetadataRequestDecision { Idle, Unchanged, Lookup }
