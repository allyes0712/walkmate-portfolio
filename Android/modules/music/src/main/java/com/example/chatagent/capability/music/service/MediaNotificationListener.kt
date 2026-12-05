package com.example.chatagent.capability.music.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import com.example.chatagent.capability.music.MediaArtworkStore
import com.example.chatagent.capability.music.ArtworkTrackIdentity
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

class MediaNotificationListener : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val artworkScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private data class Subscription(
        val controller: MediaController,
        val callback: MediaController.Callback,
        var job: Job? = null,
        var identity: ArtworkTrackIdentity? = null,
        var pendingMetadata: MediaMetadata? = null
    )
    private data class Artwork(val identity: ArtworkTrackIdentity, val path: String)
    private val subscriptions = mutableMapOf<MediaSession.Token, Subscription>()
    private val artwork = ConcurrentHashMap<MediaSession.Token, Artwork>()
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        try {
            updateControllers(controllers.orEmpty())
        } catch (error: Exception) {
            Log.w(TAG, "Could not update active media sessions", error)
        }
    }

    fun currentArtwork(token: MediaSession.Token, metadata: MediaMetadata?): String {
        val saved = artwork[token] ?: return ""
        val identity = artworkIdentity(metadata) ?: return ""
        return saved.path.takeIf { saved.identity.matches(identity) }.orEmpty()
    }

    // 수정: 식별 정보가 일시적으로 비어 있으면 기존 곡을 초기화하지 않는다.
    private fun artworkIdentity(metadata: MediaMetadata?): ArtworkTrackIdentity? {
        if (metadata == null) return null
        fun value(vararg keys: String) = keys.map { metadata.getString(it).orEmpty().trim() }
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val identity = ArtworkTrackIdentity(
            value(MediaMetadata.METADATA_KEY_MEDIA_ID),
            value(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            value(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        )
        return identity.takeIf { it.mediaId.isNotBlank() || it.title.isNotBlank() }
    }

    private fun updateControllers(controllers: List<MediaController>) {
        val active = controllers.map { it.sessionToken }.toSet()
        subscriptions.keys.toList().filter { it !in active }.forEach(::removeController)
        controllers.forEach { controller ->
            val token = controller.sessionToken
            if (token in subscriptions) return@forEach
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    try {
                        updateArtwork(token, metadata)
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not read media metadata", error)
                        removeController(token)
                    }
                }
                override fun onSessionDestroyed() {
                    removeController(token)
                }
            }
            subscriptions[token] = Subscription(controller, callback)
            try {
                controller.registerCallback(callback, handler)
                MediaArtworkStore.trace("callback=registered package=${controller.packageName}")
                updateArtwork(token, controller.metadata)
            } catch (error: Exception) {
                removeController(token)
                Log.w(TAG, "Could not subscribe to media metadata", error)
            }
        }
    }

    private fun updateArtwork(token: MediaSession.Token, metadata: MediaMetadata?) {
        val subscription = subscriptions[token] ?: return
        MediaArtworkStore.trace("callback=metadata_changed package=${subscription.controller.packageName}")
        val identity = artworkIdentity(metadata) ?: return
        val previous = subscription.identity
        // 수정: 다른 곡이 확인된 경우에만 기존 작업과 이미지 연결을 초기화한다.
        if (previous == null || !previous.matches(identity)) {
            subscription.job?.cancel()
            subscription.job = null
            artwork.remove(token)
            subscription.identity = identity
            MediaArtworkStore.trace("callback=track_changed")
        } else {
            subscription.identity = previous.merge(identity)
        }
        // 수정: 같은 곡은 처음 성공한 이미지를 계속 사용한다.
        if (artwork[token] != null) {
            MediaArtworkStore.trace("callback=artwork_retained")
            return
        }
        subscription.pendingMetadata = metadata
        if (subscription.job?.isActive == true) return
        subscription.job = artworkScope.launch {
            // 수정: 저장 중 도착한 metadata는 취소하지 않고 실패 시 다음 후보로 처리한다.
            try {
                while (isActive) {
                    val pending = subscription.pendingMetadata ?: break
                    subscription.pendingMetadata = null
                    val path = withContext(Dispatchers.IO) { MediaArtworkStore.capture(applicationContext, pending) }
                    if (path.isNotBlank() && subscriptions[token] === subscription) {
                        artwork[token] = Artwork(checkNotNull(subscription.identity), path)
                        subscription.pendingMetadata = null
                        MediaArtworkStore.trace("callback=artwork_ready package=${subscription.controller.packageName}")
                        break
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "Could not capture media artwork", error)
            }
        }
    }

    private fun removeController(token: MediaSession.Token) {
        subscriptions.remove(token)?.let {
            it.job?.cancel()
            runCatching { it.controller.unregisterCallback(it.callback) }
        }
        artwork.remove(token)
    }

    private fun stopArtworkSubscriptions() {
        runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener) }
        subscriptions.keys.toList().forEach(::removeController)
    }

    companion object {
        private const val TAG = "MediaNotifListener"
        var instance: MediaNotificationListener? = null
            private set

        /**
         * 사용자가 이 앱에 '알림 접근 허용' 권한을 부여했는지 확인합니다.
         */
        fun isNotificationAccessGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val myComponent = ComponentName(context, MediaNotificationListener::class.java)
            return enabledListeners
                .split(':')
                .mapNotNull(ComponentName::unflattenFromString)
                .any { it == myComponent }
        }

        /** 권한 허용 직후 시스템이 리스너를 다시 연결하도록 요청합니다. */
        fun requestReconnect(context: Context) {
            if (instance == null && isNotificationAccessGranted(context)) {
                requestRebind(ComponentName(context, MediaNotificationListener::class.java))
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        Log.d(TAG, "MediaNotificationListener connected")
        stopArtworkSubscriptions()
        try {
            val manager = getSystemService(MediaSessionManager::class.java)
            val component = ComponentName(this, MediaNotificationListener::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, handler)
            updateControllers(manager.getActiveSessions(component))
        } catch (error: Exception) {
            Log.w(TAG, "Could not observe active media sessions", error)
        }
    }

    override fun onListenerDisconnected() {
        stopArtworkSubscriptions()
        super.onListenerDisconnected()
        instance = null
        Log.d(TAG, "MediaNotificationListener disconnected")
    }

    override fun onDestroy() {
        stopArtworkSubscriptions()
        artworkScope.cancel()
        super.onDestroy()
        instance = null
    }
}
