package com.example.chatagent.feature.walking.data

import com.example.chatagent.feature.walking.domain.WalkState
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.representativeTrack
import com.example.chatagent.capability.music.CapturedMedia
import com.google.android.gms.maps.model.LatLng

internal fun WalkState.toHistoryRecord(timestamp: Long = System.currentTimeMillis(), fallbackAddress: String = "복구한 산책 기록"): HistoryItem? {
    val id = recordId ?: return null
    val position = activePhoto?.position ?: currentPosition.takeIf { hasAccurateLocation }
    val media = playlist.representativeTrack() ?: currentMedia
    return HistoryItem(
        id = id,
        timestamp = timestamp,
        locationAddress = activePhoto?.address?.takeIf(String::isNotBlank) ?: fallbackAddress,
        latitude = position?.latitude,
        longitude = position?.longitude,
        mediaTitle = media?.title.orEmpty(),
        mediaArtist = media?.artist.orEmpty(),
        mediaAppName = media?.appName.orEmpty(),
        isMediaPlaying = media?.isPlaying == true,
        playlist = playlist,
        note = memo,
        photoPath = activePhoto?.imagePath,
        themeMapJson = activePhoto?.themeMapJson,
        accentColorHex = activePhoto?.accentColorHex,
        colorFindTargetHex = activePhoto?.colorFindTargetHex,
        colorFindMatched = activePhoto?.colorFindMatched,
        routePoints = routePoints,
        routePointTimings = routePointTimings,
        walkDistanceMeters = totalDistanceMeters,
        walkDurationSeconds = durationSeconds,
        walkStepCount = liveStepCount,
        isWalkRecord = true
    )
}

internal fun HistoryItem.toRecoveredWalkState(startedAtMillis: Long): WalkState {
    val position = routePoints.lastOrNull()
        ?: if (latitude != null && longitude != null) LatLng(latitude, longitude) else null
    val photoPosition = if (latitude != null && longitude != null) LatLng(latitude, longitude) else position
    return WalkState(
        currentPosition = position ?: WalkState().currentPosition,
        hasAccurateLocation = position != null,
        routePoints = routePoints,
        routePointTimings = routePointTimings,
        playlist = playlist,
        currentMedia = mediaTitle.takeIf(String::isNotBlank)?.let { title ->
            CapturedMedia(title, mediaArtist, appName = mediaAppName,
                isPlaying = isMediaPlaying, hasMedia = true)
        },
        totalDistanceMeters = walkDistanceMeters,
        durationSeconds = walkDurationSeconds,
        startedAtMillis = startedAtMillis,
        lastCheckpointAtMillis = timestamp,
        recordId = id,
        liveStepCount = walkStepCount,
        isTrackingActive = true,
        isPaused = true,
        needsResumeConfirmation = true,
        wasRecovered = true,
        activePhoto = photoPath?.let { path ->
            photoPosition?.let { photoPosition ->
                com.example.chatagent.feature.walking.domain.ActiveWalkPhoto(
                    imagePath = path,
                    position = photoPosition,
                    address = locationAddress,
                    themeMapJson = themeMapJson,
                    accentColorHex = accentColorHex,
                    colorFindTargetHex = colorFindTargetHex,
                    colorFindMatched = colorFindMatched
                )
            }
        },
        memo = note
    )
}
