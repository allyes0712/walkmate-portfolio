package com.example.chatagent.feature.walking.service

import com.example.chatagent.feature.walking.domain.WalkState
import java.util.Locale

internal data class WalkNotificationText(
    val title: String,
    val content: String
)

/** Pure notification mapping kept outside the Android Service lifecycle. */
internal object WalkNotificationFormatter {
    fun format(state: WalkState, sharingWith: String? = null): WalkNotificationText {
        val distance = state.totalDistanceMeters.toInt()
        val minutes = state.durationSeconds / 60
        val seconds = state.durationSeconds % 60
        val time = if (minutes > 0) "${minutes}분 ${seconds}초" else "${seconds}초"
        val speed = String.format(Locale.KOREA, "%.1f m/s", state.currentSpeedMps)
        val playCount = state.playlist.sumOf { it.playCount.coerceAtLeast(1) }
        val music = if (state.playlist.isNotEmpty()) {
            " · ${state.playlist.size}곡 ${playCount}회"
        } else {
            ""
        }
        return WalkNotificationText(
            title = when {
                state.isPaused -> "산책 일시정지 중"
                sharingWith != null -> "${sharingWith}님에게 위치 공유 중"
                else -> "산책 기록 중"
            },
            content = "${distance}m · $time · $speed$music"
        )
    }
}
