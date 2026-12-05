package com.example.chatagent.capability.music

import android.content.Context
import android.app.Notification
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.os.BadParcelableException
import android.content.res.Resources
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.WeakHashMap
import com.example.chatagent.capability.music.BuildConfig
import kotlinx.coroutines.CancellationException
import java.io.IOException

/** Copies player-provided bitmaps into app storage so History survives player shutdown. */
object MediaArtworkStore {
    fun trace(message: String) {
        if (BuildConfig.DEBUG) Log.d("MediaArtwork", message)
    }
    private val savedBitmaps = WeakHashMap<Bitmap, Pair<Int, String>>()

    // 수정: 취소와 예상하지 못한 시스템/프로그래밍 오류는 전파하고 이미지 획득 실패만 처리한다.
    private inline fun <T> artworkAttempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (error !is SecurityException && error !is BadParcelableException &&
            error !is IllegalArgumentException && error !is IOException &&
            error !is Resources.NotFoundException
        ) throw error
        Log.w("MediaArtwork", "Artwork acquisition failed: ${error.javaClass.simpleName}", error)
        Result.failure(error)
    }

    fun capture(context: Context, metadata: MediaMetadata?): String {
        if (metadata == null) {
            trace("metadata=null")
            return ""
        }
        if (BuildConfig.DEBUG) {
            for (key in listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON)) {
                val result = artworkAttempt { metadata.getBitmap(key) }
                val bitmap = result.getOrNull()
                trace("candidate=$key present=${metadata.containsKey(key)} bitmap=${bitmap?.width}x${bitmap?.height} error=${result.exceptionOrNull()?.javaClass?.simpleName}")
            }
            for (key in listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)) {
                val result = artworkAttempt { metadata.getString(key) }
                val value = result.getOrNull()
                trace("candidate=$key present=${metadata.containsKey(key)} nonblank=${!value.isNullOrBlank()} scheme=${value?.let { Uri.parse(it).scheme }} error=${result.exceptionOrNull()?.javaClass?.simpleName}")
            }
        }
        for (key in listOf(
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON
        )) {
            val bitmap = artworkAttempt { metadata.getBitmap(key) }.getOrNull() ?: continue
            val path = save(context, bitmap)
            if (path.isNotBlank()) return path
        }
        for (key in listOf(
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI
        )) {
            val value = artworkAttempt { metadata.getString(key) }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: continue
            val uri = Uri.parse(value)
            if (uri.scheme in listOf("https", "http")) return value
            if (uri.scheme !in listOf("content", "android.resource")) continue
            val path = artworkAttempt {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val options = BitmapFactory.Options()
                while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 512) {
                    options.inSampleSize *= 2
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }?.let { bitmap ->
                    try { save(context, bitmap) } finally { bitmap.recycle() }
                }.orEmpty()
            }.onFailure { trace("uri_read_failed key=$key type=${it.javaClass.simpleName}") }.getOrDefault("")
            if (path.isNotBlank()) return path
        }
        trace("metadata_artwork=missing_or_unreadable")
        return ""
    }

    // 수정: 세션 metadata → notification largeIcon → extras largeIcon 순서로 탐색한다.
    fun captureNotification(context: Context, notification: Notification): String {
        val sessionArtwork = captureFromMediaSession(context, notification)
        if (sessionArtwork.isNotBlank()) {
            trace("final_artwork_source=media_session_metadata")
            return sessionArtwork
        }

        val icon = artworkAttempt { notification.getLargeIcon() }.getOrNull()
        trace("notification largeIcon=${icon != null}")
        val iconArtwork = icon?.let { artworkAttempt { captureIcon(context, it) }.getOrNull() }.orEmpty()
        if (iconArtwork.isNotBlank()) {
            trace("final_artwork_source=notification_largeIcon")
            return iconArtwork
        }

        for (key in listOf(Notification.EXTRA_LARGE_ICON_BIG, Notification.EXTRA_LARGE_ICON)) {
            val extra = artworkAttempt {
                readParcelable(notification.extras, key, Parcelable::class.java)
            }.getOrNull()
            trace("notification extra=$key type=${extra?.javaClass?.simpleName}")
            val path = artworkAttempt {
                when (extra) {
                    is Bitmap -> save(context, extra)
                    is Icon -> captureIcon(context, extra)
                    else -> ""
                }
            }.getOrNull().orEmpty()
            if (path.isNotBlank()) {
                trace("final_artwork_source=notification_extras key=$key")
                return path
            }
        }
        trace("final_artwork_source=none")
        return ""
    }

    // 수정: 알림에 포함된 토큰으로 해당 미디어 세션의 앨범아트를 직접 조회한다.
    private fun captureFromMediaSession(context: Context, notification: Notification): String {
        val token = artworkAttempt {
            readParcelable(notification.extras, Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        }.getOrNull()
        trace("media_session tokenPresent=${token != null}")
        if (token == null) return ""
        val controller = artworkAttempt { MediaController(context, token) }.getOrNull()
        trace("media_session controllerCreated=${controller != null}")
        if (controller == null) return ""
        return artworkAttempt {
            trace("media_session package=${controller.packageName}")
            val metadata = controller.metadata
            trace("media_session metadataPresent=${metadata != null}")
            // capture()가 ART/ALBUM_ART/DISPLAY_ICON 및 URI 후보 로그를 기록한다.
            capture(context, metadata)
        }.getOrNull().orEmpty()
    }

    // 수정: API 33 이상은 typed overload, 이전 버전은 타입 검사 후 반환한다.
    private fun <T : Parcelable> readParcelable(bundle: Bundle, key: String, type: Class<T>): T? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            bundle.getParcelable(key, type)
        } else {
            @Suppress("DEPRECATION")
            val value = bundle.getParcelable<Parcelable>(key)
            if (type.isInstance(value)) type.cast(value) else null
        }
    }

    // 수정: notification과 extras의 Icon에 동일한 이미지 저장 경로를 사용한다.
    private fun captureIcon(context: Context, icon: Icon): String {
        val drawable = icon.loadDrawable(context) ?: return ""
        val longest = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight, 1)
        val scale = minOf(1f, 512f / longest)
        return save(context, drawable.toBitmap(
            width = (drawable.intrinsicWidth * scale).toInt().coerceIn(1, 512),
            height = (drawable.intrinsicHeight * scale).toInt().coerceIn(1, 512)
        ))
    }

    @Synchronized
    fun save(context: Context, bitmap: Bitmap): String {
        if (bitmap.isRecycled) return ""
        savedBitmaps[bitmap]?.let { (generation, path) ->
            if (generation == bitmap.generationId && File(path).isFile) {
                trace("save=cache_hit file=${File(path).name}")
                return path
            }
        }
        return try {
            val scale = minOf(1f, 512f / maxOf(bitmap.width, bitmap.height))
            val resized = if (scale < 1f) Bitmap.createScaledBitmap(
                bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1), true
            ) else bitmap
            val bytes = try {
                ByteArrayOutputStream().use { output ->
                    check(resized.compress(Bitmap.CompressFormat.PNG, 100, output))
                    output.toByteArray()
                }
            } finally {
                if (resized !== bitmap) resized.recycle()
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            val directory = File(context.filesDir, "media_artwork").apply { mkdirs() }
            val target = File(directory, "$hash.png")
            if (!target.isFile) {
                val temporary = File.createTempFile("artwork_", ".tmp", directory)
                try {
                    temporary.writeBytes(bytes)
                    check(temporary.renameTo(target))
                } finally {
                    temporary.delete()
                }
            }
            trace("save=success file=${target.name} bytes=${target.length()} exists=${target.isFile}")
            target.absolutePath.also { savedBitmaps[bitmap] = bitmap.generationId to it }
        } catch (error: CancellationException) {
            // 수정: 이미지 저장 중 취소 신호는 fallback으로 바꾸지 않는다.
            throw error
        } catch (error: Exception) {
            Log.w("MediaArtwork", "Could not store player artwork", error)
            ""
        }
    }
}
