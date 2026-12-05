package com.example.chatagent.feature.walking.domain

import android.graphics.Bitmap
import com.example.colorfind.PhotoColorAnalyzer
import java.io.File

/** Compatibility facade for existing WalkMate callers; analysis lives in :colorfind. */
object PhotoColorMatch {
    private val analyzer = PhotoColorAnalyzer()

    fun matches(photoPath: String, targetHex: String): Boolean? =
        analyzer.analyze(File(photoPath), targetHex)?.matched

    fun percent(bitmap: Bitmap, targetHex: String): Int =
        analyzer.analyze(bitmap, targetHex)?.matchingPercent ?: 0

    fun percent(photoPath: String, targetHex: String): Int? =
        analyzer.analyze(File(photoPath), targetHex)?.matchingPercent
}
