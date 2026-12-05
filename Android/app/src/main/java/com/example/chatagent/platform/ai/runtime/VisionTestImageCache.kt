package com.example.chatagent.platform.ai.runtime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Converts a gallery Uri into a bounded JPEG in app cache so the native helper can open a file FD. */
object VisionTestImageCache {
    private const val MAX_DIMENSION = 1024

    suspend fun copyFromGallery(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
        val type = context.contentResolver.getType(uri)
        require(type == null || type.startsWith("image/")) { "이미지 파일을 선택해주세요." }
        val directory = File(context.cacheDir, "vision_image_test")
        require(directory.isDirectory || directory.mkdirs()) { "테스트 캐시를 만들 수 없습니다." }
        val destination = File.createTempFile("image-", ".jpg", directory)
        try {
            val bitmap = decodeScaled(context, uri)
            try {
                destination.outputStream().buffered().use { output ->
                    require(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                        "선택한 이미지를 JPEG로 복사하지 못했습니다."
                    }
                }
            } finally { bitmap.recycle() }
            require(destination.isFile && destination.length() > 0L) { "테스트 이미지가 비어 있습니다." }
            destination
        } catch (error: Throwable) {
            destination.delete()
            throw error
        }
    }

    private fun decodeScaled(context: Context, uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                require(width > 0 && height > 0) { "이미지 크기를 읽을 수 없습니다." }
                val scale = MAX_DIMENSION.toDouble() / maxOf(width, height).coerceAtLeast(MAX_DIMENSION)
                decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = context.contentResolver.openInputStream(uri)
            ?: error("선택한 이미지를 열 수 없습니다.")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "이미지 크기를 읽을 수 없습니다." }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("선택한 이미지를 읽을 수 없습니다.")
    }
}
