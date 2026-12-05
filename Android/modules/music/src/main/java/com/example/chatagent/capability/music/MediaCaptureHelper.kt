package com.example.chatagent.capability.music

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log
import com.example.chatagent.capability.music.service.MediaNotificationListener

data class CapturedMedia(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val appName: String = "",
    val sourcePackage: String = "",
    val isPlaying: Boolean = false,
    val hasMedia: Boolean = false,
    val isPermissionGranted: Boolean = true,
    val artworkUrl: String = "",
    val externalTrackId: Long? = null,
    val collectionId: Long? = null,
    val trackViewUrl: String = "",
    val previewUrl: String = "",
    val genre: String = "",
    val releaseDate: String = "",
    val metadataSource: String = "MEDIA_SESSION",
    val playCount: Int = 1,
    /** 곡 길이는 History JSON에도 보존한다. 현재 재생 위치(positionMs)는 일시 상태다. */
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    /** 산책에서 이 곡의 재생이 확정된 순번. 과거 기록에는 순번이 없다. */
    val walkPlayPositions: List<Int> = emptyList()
)

object MediaCaptureHelper {
    private const val TAG = "MediaCaptureHelper"

    // 수정: 미디어 캡처 화면에서도 동일한 알림 앨범아트 fallback을 사용한다.
    internal fun captureMatchingNotificationArtwork(context: Context, packageName: String, title: String): String {
        return try {
            val notifications = MediaNotificationListener.instance?.activeNotifications ?: run {
                MediaArtworkStore.trace("notification_fallback listener_unavailable")
                return ""
            }
            MediaArtworkStore.trace("notification_fallback package=$packageName samePackageCount=${notifications.count { it.packageName == packageName }}")
            notifications.asSequence().filter {
                it.packageName == packageName &&
                    it.notification.extras.getCharSequence("android.title")?.toString()?.trim()
                        .equals(title.trim(), ignoreCase = true) &&
                    (it.notification.extras.containsKey("android.mediaSession") ||
                        it.notification.extras.getString("android.template")?.contains("MediaStyle") == true)
            }.map { MediaArtworkStore.captureNotification(context, it.notification) }
                .firstOrNull { it.isNotBlank() }.orEmpty()
        } catch (error: Exception) {
            Log.w(TAG, "Could not read matching notification artwork", error)
            ""
        }
    }

    /**
     * 현재 안드로이드 시스템에서 실행 및 재생 중인 미디어(음악, 영상 등) 정보를 캡처합니다.
     */
    fun captureCurrentMedia(context: Context): CapturedMedia {
        val permissionGranted = MediaNotificationListener.isNotificationAccessGranted(context)

        // 1. 알림 접근 허용 권한이 아직 없는 경우
        if (!permissionGranted) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val isMusicActive = audioManager?.isMusicActive == true
            return if (isMusicActive) {
                CapturedMedia(
                    title = "오디오 재생 중 (알림 권한 필요)",
                    artist = "",
                    appName = "미디어 플레이어",
                    isPlaying = true,
                    hasMedia = true,
                    isPermissionGranted = false
                )
            } else {
                CapturedMedia(
                    title = "재생 중인 미디어 없음",
                    artist = "",
                    appName = "",
                    isPlaying = false,
                    hasMedia = false,
                    isPermissionGranted = false
                )
            }
        }

        // 2. MediaSessionManager를 통해 활성 세션(Spotify, Melon, YouTube, Samsung Music 등) 조회
        try {
            val mediaSessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val componentName = ComponentName(context, MediaNotificationListener::class.java)
            val controllers = mediaSessionManager?.getActiveSessions(componentName)

            if (!controllers.isNullOrEmpty()) {
                // 메타데이터가 비어 있는 시스템/캐스트 세션이 앞에 와도 실제 곡 세션을 놓치지 않도록
                // 모든 세션을 재생 우선순위로 정렬한 뒤 유효한 메타데이터를 찾을 때까지 순회한다.
                val rankedControllers = controllers.sortedByDescending { controller ->
                    when (controller.playbackState?.state) {
                        PlaybackState.STATE_PLAYING -> 4
                        PlaybackState.STATE_BUFFERING,
                        PlaybackState.STATE_CONNECTING,
                        PlaybackState.STATE_FAST_FORWARDING,
                        PlaybackState.STATE_REWINDING -> 3
                        PlaybackState.STATE_PAUSED -> 2
                        PlaybackState.STATE_NONE,
                        PlaybackState.STATE_STOPPED -> 0
                        else -> 1
                    }
                }
                for (controller in rankedControllers) {
                    val metadata = controller.metadata
                    // 일부 플레이어는 표준 키를 빈 문자열로 넣고 DISPLAY_* 키만 채운다.
                    // Elvis 연산자는 빈 문자열을 건너뛰지 않으므로 첫 non-blank 값을 명시적으로 고른다.
                    val title = listOf(
                        metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
                        metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                        metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
                    ).firstOrNull { !it.isNullOrBlank() }.orEmpty()

                    val artist = listOf(
                        metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                        metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                        metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR),
                        metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                    ).firstOrNull { !it.isNullOrBlank() }.orEmpty()

                    val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
                    val playbackState = controller.playbackState
                    val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
                    val durationMs = metadata
                        ?.getLong(MediaMetadata.METADATA_KEY_DURATION)
                        ?.takeIf { it > 0L }
                    val positionMs = playbackState
                        ?.position
                        ?.takeIf { it >= 0L }

                    val pm = context.packageManager
                    val appName = try {
                        val appInfo = pm.getApplicationInfo(controller.packageName, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (e: Exception) {
                        controller.packageName
                    }

                    if (title.isNotBlank() || artist.isNotBlank()) {
                        MediaArtworkStore.trace("capture package=${controller.packageName} playing=$isPlaying titlePresent=${title.isNotBlank()}")
                        return CapturedMedia(
                            title = if (title.isNotBlank()) title else "재생 중인 미디어",
                            artist = artist,
                            album = album,
                            // 수정: iTunes는 플레이어가 제공하지 않은 장르만 보충한다.
                            genre = metadata?.getString(MediaMetadata.METADATA_KEY_GENRE).orEmpty(),
                            appName = appName,
                            sourcePackage = controller.packageName,
                            isPlaying = isPlaying,
                            hasMedia = true,
                            isPermissionGranted = true,
                            durationMs = durationMs,
                            positionMs = positionMs,
                            artworkUrl = MediaNotificationListener.instance
                                ?.currentArtwork(controller.sessionToken, metadata).orEmpty().ifBlank {
                                    MediaArtworkStore.capture(context, metadata)
                                }.ifBlank {
                                captureMatchingNotificationArtwork(context, controller.packageName, title)
                            }
                        )
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException while accessing active sessions: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Error querying active sessions: ${e.message}", e)
        }

        // 3. Fallback: MediaNotificationListener 인스턴스를 통한 활성 알림 확인
        val listener = MediaNotificationListener.instance
        if (listener != null) {
            try {
                val notifs = listener.activeNotifications
                for (sbn in notifs) {
                    val extras = sbn.notification?.extras ?: continue
                    val template = extras.getString("android.template")
                    val isMedia = template?.contains("MediaStyle", ignoreCase = true) == true ||
                            extras.containsKey("android.mediaSession")
                    if (isMedia) {
                        val title = extras.getCharSequence("android.title")?.toString() ?: ""
                        val text = extras.getCharSequence("android.text")?.toString() ?: ""
                        val pm = context.packageManager
                        val appName = try {
                            val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                            pm.getApplicationLabel(appInfo).toString()
                        } catch (e: Exception) {
                            sbn.packageName
                        }
                        if (title.isNotBlank()) {
                            return CapturedMedia(
                                title = title,
                                artist = text,
                                appName = appName,
                                sourcePackage = sbn.packageName,
                                artworkUrl = MediaArtworkStore.captureNotification(context, sbn.notification),
                                isPlaying = true,
                                hasMedia = true,
                                isPermissionGranted = true
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error checking active notifications: ${e.message}")
            }
        }

        // 4. AudioManager 상태 확인 (오디오 포커스가 열려있는지)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val isMusicActive = audioManager?.isMusicActive == true
        return if (isMusicActive) {
            CapturedMedia(
                title = "오디오 재생 중",
                artist = "",
                appName = "",
                isPlaying = true,
                hasMedia = true,
                isPermissionGranted = true
            )
        } else {
            CapturedMedia(
                title = "재생 중인 미디어 없음",
                artist = "",
                appName = "",
                isPlaying = false,
                hasMedia = false,
                isPermissionGranted = true
            )
        }
    }
}
