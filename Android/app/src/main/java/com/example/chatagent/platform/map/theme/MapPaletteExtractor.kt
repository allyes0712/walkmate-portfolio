package com.example.chatagent.platform.map.theme

import com.example.chatagent.platform.map.theme.ExtractedMapTheme
import com.example.chatagent.platform.map.theme.MapPaletteExtractor
import com.example.chatagent.platform.map.theme.PaletteOption

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ExtractedMapTheme(
    val mapStyleJson: String,
    val accentColorHex: String,
    val landscapeHex: String,
    val manMadeHex: String,
    val waterHex: String,
    val naturalHex: String
)

object MapPaletteExtractor {

    /**
     * 선택한 사진 Uri를 앱 내부 저장소(filesDir/history_photos)에 24-bit 트루컬러 및 EXIF 정방향 회전을 반영하여 영구 복사 저장합니다.
     */
    suspend fun saveImageLocally(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val orientation = getExifOrientation(context, uri)

            // 1. 이미지 크기 메타데이터 확인 (다운샘플링 목적)
            val inputStream = contentResolver.openInputStream(uri) ?: return@withContext null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(inputStream, null, options)
            inputStream.close()

            var sampleSize = 1
            val maxDim = Math.max(options.outWidth, options.outHeight)
            while (maxDim / sampleSize > 1280) {
                sampleSize *= 2
            }

            // 2. 적정 해상도로 실제 디코딩 (ARGB_8888 트루컬러 보존)
            val secondStream = contentResolver.openInputStream(uri) ?: return@withContext null
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = BitmapFactory.decodeStream(secondStream, null, decodeOptions)
            secondStream.close()

            if (rawBitmap == null) return@withContext null

            // 3. EXIF 회전각을 반영하여 정방향으로 물리적 회전
            val bitmap = rotateBitmapByExif(rawBitmap, orientation)

            // 4. 파일 저장 (품질 92%로 원본 색상과 디테일 보존)
            val photosDir = File(context.filesDir, "history_photos").apply { if (!exists()) mkdirs() }
            val destFile = File(photosDir, "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (bitmap != rawBitmap && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
            }
            bitmap.recycle()

            destFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 저장된 로컬 사진 파일에서 색상 팔레트를 분석하고,
     * 길(도로)은 순백색(#FFFFFF)으로 남기며 비도로 영역(대지, 구획, 자연, 물)만 사진 톤으로 물들이는
     * 동적 Google Maps Styler JSON을 생성합니다.
     */
    suspend fun extractMapTheme(photoPath: String): ExtractedMapTheme? = withContext(Dispatchers.IO) {
        try {
            val file = File(photoPath)
            if (!file.exists()) return@withContext null

            // 팔레트 분석용 작은 썸네일 디코딩 (ARGB_8888 색상 정확도 보존)
            val options = BitmapFactory.Options().apply {
                inSampleSize = 4
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(photoPath, options) ?: return@withContext null

            val palette = Palette.from(bitmap).generate()
            bitmap.recycle()

            val dominantColor = palette.getDominantColor(0xFF888888.toInt())
            val mutedColor = palette.getMutedColor(dominantColor)
            val vibrantColor = palette.getVibrantColor(dominantColor)
            val lightMutedColor = palette.getLightMutedColor(mutedColor)
            val lightVibrantColor = palette.getLightVibrantColor(vibrantColor)

            // 1. 대지/배경 색상 (Landscape): 채도 낮추고 명도를 92%~95%로 극대화한 밝은 파스텔톤
            val landscapeHex = adjustHslHex(
                sourceColor = lightMutedColor.takeIf { it != dominantColor } ?: dominantColor,
                targetSaturation = 0.16f,
                targetLightness = 0.94f
            )

            // 2. 도시/건물 블록 (Man-made): 대지보다 살짝 뚜렷한 파스텔톤 (명도 88%~90%)
            val manMadeHex = adjustHslHex(
                sourceColor = mutedColor,
                targetSaturation = 0.22f,
                targetLightness = 0.89f
            )

            // 3. 공원 및 녹지 구획 (Natural): 자연스럽고 산뜻한 톤
            val naturalHex = adjustHslHex(
                sourceColor = lightVibrantColor.takeIf { it != dominantColor } ?: mutedColor,
                targetSaturation = 0.26f,
                targetLightness = 0.91f
            )

            // 4. 수변/물 (Water): 사진의 쿨톤 또는 보조 스와치 활용
            val waterHex = adjustHslHex(
                sourceColor = palette.getDarkMutedColor(dominantColor),
                targetSaturation = 0.30f,
                targetLightness = 0.85f
            )

            // 5. 산책로 궤적 및 마커 포인트 강조색 (Vibrant Accent)
            val accentHex = adjustHslHex(
                sourceColor = vibrantColor.takeIf { it != dominantColor } ?: dominantColor,
                targetSaturation = 0.75f,
                targetLightness = 0.48f
            )

            // 6. 길(도로)을 순백색(#FFFFFF)으로 고정한 미니멀 스타일 JSON 생성
            val mapJson = """
                [
                  {
                    "elementType": "labels",
                    "stylers": [{ "visibility": "off" }]
                  },
                  {
                    "featureType": "administrative",
                    "elementType": "geometry",
                    "stylers": [{ "visibility": "off" }]
                  },
                  {
                    "featureType": "poi",
                    "stylers": [{ "visibility": "off" }]
                  },
                  {
                    "featureType": "road",
                    "elementType": "geometry",
                    "stylers": [{ "color": "#ffffff" }]
                  },
                  {
                    "featureType": "road",
                    "elementType": "geometry.stroke",
                    "stylers": [{ "color": "#e0e0df" }, { "weight": 1.2 }]
                  },
                  {
                    "featureType": "road.highway",
                    "elementType": "geometry",
                    "stylers": [{ "color": "#ffffff" }]
                  },
                  {
                    "featureType": "road.highway",
                    "elementType": "geometry.stroke",
                    "stylers": [{ "color": "#d5d5d5" }, { "weight": 1.5 }]
                  },
                  {
                    "featureType": "road",
                    "elementType": "labels",
                    "stylers": [{ "visibility": "off" }]
                  },
                  {
                    "featureType": "transit",
                    "stylers": [{ "visibility": "off" }]
                  },
                  {
                    "featureType": "water",
                    "elementType": "geometry",
                    "stylers": [{ "color": "$waterHex" }]
                  },
                  {
                    "featureType": "landscape",
                    "elementType": "geometry",
                    "stylers": [{ "color": "$landscapeHex" }]
                  },
                  {
                    "featureType": "landscape.man_made",
                    "elementType": "geometry",
                    "stylers": [{ "color": "$manMadeHex" }]
                  },
                  {
                    "featureType": "landscape.natural",
                    "elementType": "geometry",
                    "stylers": [{ "color": "$naturalHex" }]
                  }
                ]
            """.trimIndent()

            ExtractedMapTheme(
                mapStyleJson = mapJson,
                accentColorHex = accentHex,
                landscapeHex = landscapeHex,
                manMadeHex = manMadeHex,
                waterHex = waterHex,
                naturalHex = naturalHex
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * 사진에서 스포이트 대화상자용 추천 팔레트 후보 목록을 추출합니다.
     */
    suspend fun extractPaletteOptions(photoPath: String): List<PaletteOption> = withContext(Dispatchers.IO) {
        val file = File(photoPath)
        if (!file.exists()) return@withContext emptyList()

        val options = BitmapFactory.Options().apply {
            inSampleSize = 4
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawBitmap = BitmapFactory.decodeFile(photoPath, options) ?: return@withContext emptyList()
        val orientation = getExifOrientation(photoPath)
        val bitmap = rotateBitmapByExif(rawBitmap, orientation)

        val palette = Palette.from(bitmap).generate()
        bitmap.recycle()

        val dominant = palette.getDominantColor(0xFF647766.toInt())
        val vibrant = palette.getVibrantColor(dominant)
        val muted = palette.getMutedColor(dominant)
        val lightVibrant = palette.getLightVibrantColor(vibrant)
        val lightMuted = palette.getLightMutedColor(muted)
        val darkVibrant = palette.getDarkVibrantColor(vibrant)

        val result = mutableListOf<PaletteOption>()

        // 1. 기본 추천 대표색 (지도 가독성 스마트 보정 적용)
        val recommendedHex = adjustHslHex(vibrant.takeIf { it != dominant } ?: dominant, 0.75f, 0.48f)
        val recommendedColor = runCatching { android.graphics.Color.parseColor(recommendedHex) }.getOrDefault(dominant)
        result.add(PaletteOption("추천 대표색", recommendedHex, recommendedColor))

        // 2. 사진에서 실제 추출된 원본 팔레트 색상들 (인위적 왜곡 없이 100% 원본 색상 제공)
        fun addIfUnique(name: String, colorInt: Int) {
            val hex = String.format("#%06X", 0xFFFFFF and colorInt).lowercase()
            if (result.none { it.hex.equals(hex, ignoreCase = true) }) {
                result.add(PaletteOption(name, hex, colorInt))
            }
        }

        addIfUnique("지배색", dominant)
        addIfUnique("생생한 색", vibrant)
        addIfUnique("밝은 색", lightVibrant)
        addIfUnique("은은한 색", muted)
        addIfUnique("깊은 색", darkVibrant)

        result
    }

    /**
     * 색상의 채도(Saturation)와 명도(Lightness)를 지도 위 가독성에 맞추어 스마트 보정합니다.
     * 무채색(흰색, 회색, 검정 등)인 경우 색조 노이즈로 인한 엉뚱한 원색 변환을 방지합니다.
     */
    fun adjustHslHex(
        sourceColor: Int,
        targetSaturation: Float = 0.75f,
        targetLightness: Float = 0.48f
    ): String {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(sourceColor, hsl)

        // 무채색(채도가 10% 미만인 흰색/회색/검정 등) 보호:
        // 색조(Hue) 노이즈 때문에 엉뚱한 원색으로 튀는 것을 방지
        if (hsl[1] < 0.10f) {
            // 원본의 무채색 특성을 유지하면서 지도 도로(#FFFFFF)와의 대비를 위해 명도만 적절히 조율
            hsl[1] = hsl[1].coerceAtMost(0.12f)
            hsl[2] = if (targetLightness > 0.80f) {
                targetLightness // 배경색용 밝은 톤
            } else {
                hsl[2].coerceIn(0.25f, 0.65f) // 포인트용 식별 가능한 명도
            }
        } else {
            // 유채색인 경우: 목표 채도와 명도를 적절히 반영
            hsl[1] = targetSaturation.coerceIn(0.05f, 0.95f)
            hsl[2] = targetLightness.coerceIn(0.10f, 0.98f)
        }
        val finalColor = ColorUtils.HSLToColor(hsl)
        return String.format("#%06X", 0xFFFFFF and finalColor).lowercase()
    }

    /**
     * 지정한 픽셀 (cx, cy) 주변의 (2*radius+1)^2 영역의 색상 평균을 계산하여
     * 스마트폰 카메라의 센서 노이즈나 압축 아티팩트(단일 픽셀 이상치)를 제거한 정확한 색상을 반환합니다.
     */
    fun sampleAverageColor(bmp: Bitmap, cx: Int, cy: Int, radius: Int = 2): Int {
        var totalR = 0L
        var totalG = 0L
        var totalB = 0L
        var count = 0

        val minX = (cx - radius).coerceAtLeast(0)
        val maxX = (cx + radius).coerceAtMost(bmp.width - 1)
        val minY = (cy - radius).coerceAtLeast(0)
        val maxY = (cy + radius).coerceAtMost(bmp.height - 1)

        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val p = bmp.getPixel(x, y)
                totalR += (p shr 16) and 0xFF
                totalG += (p shr 8) and 0xFF
                totalB += p and 0xFF
                count++
            }
        }

        if (count == 0) return bmp.getPixel(cx, cy)
        val avgR = (totalR / count).toInt().coerceIn(0, 255)
        val avgG = (totalG / count).toInt().coerceIn(0, 255)
        val avgB = (totalB / count).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(avgR, avgG, avgB)
    }

    /**
     * EXIF 회전각 메타데이터에 맞춰 비트맵을 물리적으로 정방향 회전시킵니다.
     */
    fun rotateBitmapByExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated != bitmap && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return rotated
    }

    /**
     * Uri로부터 EXIF 회전각 메타데이터를 추출합니다.
     */
    fun getExifOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    /**
     * 파일 경로로부터 EXIF 회전각 메타데이터를 추출합니다.
     */
    fun getExifOrientation(path: String): Int {
        return try {
            val exif = ExifInterface(path)
            exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }
}

/**
 * 스포이트 색상 선택기에서 사용자에게 제안할 추천 팔레트 항목
 */
data class PaletteOption(
    val name: String,
    val hex: String,
    val colorInt: Int
)
