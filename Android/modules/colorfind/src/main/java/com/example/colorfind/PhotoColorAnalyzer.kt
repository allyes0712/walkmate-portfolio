package com.example.colorfind

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.File

data class ColorFindAnalysis(
    val targetHex: String,
    val matchingPercent: Int,
    val matchingPixels: Int,
    val sampledPixels: Int,
    val matched: Boolean
)

/** Analyzes photo pixels; the host app's separately selected accent color is never an input. */
class PhotoColorAnalyzer(private val matcher: ColorFamilyMatcher = ColorFamilyMatcher()) {
    fun analyze(bitmap: Bitmap, targetHex: String): ColorFindAnalysis? {
        val target = runCatching { Color.parseColor(targetHex) }.getOrNull() ?: return null
        val targetHsv = FloatArray(3)
        Color.colorToHSV(target, targetHsv)
        val pixelHsv = FloatArray(3)
        val step = (maxOf(bitmap.width, bitmap.height) / matcher.config.sampleMaxDimension).coerceAtLeast(1)
        var examined = 0
        var matching = 0
        for (y in 0 until bitmap.height step step) {
            for (x in 0 until bitmap.width step step) {
                Color.colorToHSV(bitmap.getPixel(x, y), pixelHsv)
                if (matcher.matches(targetHsv[0], pixelHsv[0], pixelHsv[1], pixelHsv[2])) matching++
                examined++
            }
        }
        val percent = if (examined == 0) 0 else matching * 100 / examined
        return ColorFindAnalysis(targetHex, percent, matching, examined,
            percent >= matcher.config.minCoveragePercent)
    }

    /** Decodes a bounded image from an app-readable local file; null means it cannot be analyzed. */
    fun analyze(photoFile: File, targetHex: String): ColorFindAnalysis? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photoFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = (maxOf(bounds.outWidth, bounds.outHeight) / matcher.config.decodeMaxDimension).coerceAtLeast(1)
        val bitmap = BitmapFactory.decodeFile(photoFile.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return try { analyze(bitmap, targetHex) } finally { bitmap.recycle() }
    }
}
