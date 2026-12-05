package com.example.chatagent.capability.music

import android.app.Notification
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.music.MediaArtworkStore
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

// 수정: 실제 framework Token/Parcelable로 탐색 우선순위를 검증한다.
@RunWith(AndroidJUnit4::class)
class MediaArtworkStoreInstrumentedTest {
    @Test
    fun sessionArtworkPrecedesNotificationAndExtrasWithFallbacks() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(base.cacheDir, "artwork-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getFilesDir(): File = directory
        }
        val red = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val blue = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val green = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val session = MediaSession(base, "artwork-test")
        try {
            val redPath = MediaArtworkStore.save(context, red)
            val bluePath = MediaArtworkStore.save(context, blue)
            val greenPath = MediaArtworkStore.save(context, green)
            session.setMetadata(MediaMetadata.Builder()
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, red).build())
            @Suppress("DEPRECATION")
            val notification = Notification.Builder(base).setLargeIcon(blue).build()
            notification.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION, session.sessionToken)
            notification.extras.putParcelable(Notification.EXTRA_LARGE_ICON_BIG, green)
            assertEquals(redPath, MediaArtworkStore.captureNotification(context, notification))

            session.setMetadata(MediaMetadata.Builder().build())
            assertEquals(bluePath, MediaArtworkStore.captureNotification(context, notification))

            val extrasOnly = Notification().apply {
                extras.putParcelable(Notification.EXTRA_LARGE_ICON, green)
            }
            assertEquals(greenPath, MediaArtworkStore.captureNotification(context, extrasOnly))
            assertEquals("", MediaArtworkStore.captureNotification(context, Notification()))
        } finally {
            session.release()
            red.recycle()
            blue.recycle()
            green.recycle()
            directory.deleteRecursively()
        }
    }
}
