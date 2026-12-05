package com.example.chatagent.capability.music.capture

import android.content.ComponentName
import android.content.Context
import android.app.Notification
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.util.Log
import com.example.chatagent.capability.music.service.MediaNotificationListener
import com.example.chatagent.capability.music.MediaArtworkStore
import com.example.chatagent.capability.music.MediaCaptureHelper

data class CurrentMediaInfo(
    val sourcePackage: String = "",
    val sourceAppName: String = "",
    val mediaId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long? = null,
    val playbackPositionMs: Long? = null,
    val positionUpdatedAtElapsedMs: Long? = null,
    val playbackSpeed: Float = 1f,
    val playbackState: String = "NONE",
    val hasMedia: Boolean = false,
    // 수정: iTunes 결과와 별개로 플레이어에서 받은 앨범아트를 화면에 전달한다.
    val artworkUrl: String = "",
    val genre: String = ""
)

class CurrentMediaRepository(private val context: Context) {

    fun hasNotificationAccess(): Boolean =
        MediaNotificationListener.isNotificationAccessGranted(context)

    fun getCurrentMedia(): CurrentMediaInfo {
        if (!hasNotificationAccess()) return CurrentMediaInfo()

        return try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
            val listener = ComponentName(context, MediaNotificationListener::class.java)
            val controllers = manager.getActiveSessions(listener)
            controllers
                .sortedByDescending(::playbackPriority)
                .firstNotNullOfOrNull(::toMediaInfo)
                ?: fromMediaNotification()
        } catch (error: Exception) {
            // A player may disappear while its session or notification is being read.
            Log.w(TAG, "Could not read current media", error)
            CurrentMediaInfo()
        }
    }

    private fun fromMediaNotification(): CurrentMediaInfo {
        val notification = MediaNotificationListener.instance
            ?.activeNotifications
            ?.firstOrNull { statusBarNotification ->
                val extras = statusBarNotification.notification.extras
                extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
                    extras.getString(Notification.EXTRA_TEMPLATE)
                        ?.contains("MediaStyle", ignoreCase = true) == true
            } ?: return CurrentMediaInfo()

        val extras = notification.notification.extras
        val packageName = notification.packageName
        val appName = runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && artist.isBlank()) return CurrentMediaInfo()

        return CurrentMediaInfo(
            sourcePackage = packageName,
            sourceAppName = appName,
            title = title,
            artist = artist,
            playbackState = "UNKNOWN (notification fallback)",
            artworkUrl = MediaArtworkStore.captureNotification(context, notification.notification),
            hasMedia = true
        )
    }

    private fun playbackPriority(controller: MediaController): Int =
        when (controller.playbackState?.state) {
            PlaybackState.STATE_PLAYING -> 5
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING -> 4
            PlaybackState.STATE_PAUSED -> 3
            PlaybackState.STATE_STOPPED -> 1
            else -> 2
        }

    private fun toMediaInfo(controller: MediaController): CurrentMediaInfo? {
        val metadata = controller.metadata
        val title = firstNonBlank(
            metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
            metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
        )
        val artist = firstNonBlank(
            metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
            metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR),
            metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        )
        val mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID).orEmpty()
        val playbackState = controller.playbackState
        // A controller without text metadata is still useful for capture/tempo lifecycle state.
        if (title.isBlank() && artist.isBlank() && mediaId.isBlank() && playbackState == null) return null

        val packageName = controller.packageName
        val appName = runCatching {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)

        return CurrentMediaInfo(
            sourcePackage = packageName,
            sourceAppName = appName,
            mediaId = mediaId,
            title = title,
            artist = artist,
            album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            // 수정: 장르도 플레이어가 제공하면 우선 사용한다.
            genre = metadata?.getString(MediaMetadata.METADATA_KEY_GENRE).orEmpty(),
            durationMs = metadata
                ?.getLong(MediaMetadata.METADATA_KEY_DURATION)
                ?.takeIf { it > 0L },
            playbackPositionMs = playbackState?.currentPositionMs(),
            positionUpdatedAtElapsedMs = playbackState?.lastPositionUpdateTime?.takeIf { it > 0L },
            playbackSpeed = playbackState?.playbackSpeed ?: 1f,
            playbackState = playbackStateName(playbackState?.state),
            // 수정: 콜백에서 보존한 이미지 우선, metadata와 같은 곡 알림 순으로 조회한다.
            artworkUrl = MediaNotificationListener.instance
                ?.currentArtwork(controller.sessionToken, metadata).orEmpty().ifBlank {
                    MediaArtworkStore.capture(context, metadata)
                }.ifBlank {
                    MediaCaptureHelper.captureMatchingNotificationArtwork(context, packageName, title)
                },
            hasMedia = true
        )
    }

    private fun firstNonBlank(vararg values: String?): String =
        values.firstOrNull { !it.isNullOrBlank() }.orEmpty()

    private fun playbackStateName(state: Int?): String = when (state) {
        PlaybackState.STATE_PLAYING -> "PLAYING"
        PlaybackState.STATE_PAUSED -> "PAUSED"
        PlaybackState.STATE_BUFFERING -> "BUFFERING"
        PlaybackState.STATE_CONNECTING -> "CONNECTING"
        PlaybackState.STATE_STOPPED -> "STOPPED"
        PlaybackState.STATE_FAST_FORWARDING -> "FAST_FORWARDING"
        PlaybackState.STATE_REWINDING -> "REWINDING"
        PlaybackState.STATE_SKIPPING_TO_NEXT -> "SKIPPING_NEXT"
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "SKIPPING_PREVIOUS"
        PlaybackState.STATE_ERROR -> "ERROR"
        else -> "NONE"
    }

    private fun PlaybackState.currentPositionMs(): Long? {
        if (position < 0L) return null
        if (state != PlaybackState.STATE_PLAYING || lastPositionUpdateTime <= 0L) return position
        val elapsed = (SystemClock.elapsedRealtime() - lastPositionUpdateTime).coerceAtLeast(0L)
        return (position + elapsed * playbackSpeed).toLong().coerceAtLeast(0L)
    }

    private companion object {
        const val TAG = "CurrentMediaRepository"
    }
}
