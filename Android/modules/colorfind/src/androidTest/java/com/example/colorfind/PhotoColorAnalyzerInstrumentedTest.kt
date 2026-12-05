package com.example.colorfind

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoColorAnalyzerInstrumentedTest {
    @Test fun photoHueFamilyDeterminesSuccess() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(Color.rgb(220, 40, 40))
            val analysis = requireNotNull(PhotoColorAnalyzer().analyze(image, "#F05A69"))
            assertTrue(analysis.matched)
            assertTrue(analysis.matchingPercent >= 1)
            assertFalse(requireNotNull(PhotoColorAnalyzer().analyze(image, "#397FE7")).matched)
        } finally { image.recycle() }
    }

    @Test fun smallColorPatchDoesNotCompleteTheChallenge() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(Color.GRAY)
            val target = Color.parseColor("#397FE7")
            for (y in 0 until 4) for (x in 0 until 100) image.setPixel(x, y, target)
            assertFalse(requireNotNull(PhotoColorAnalyzer().analyze(image, "#397FE7")).matched)
            for (x in 0 until 100) image.setPixel(x, 4, target)
            assertTrue(requireNotNull(PhotoColorAnalyzer().analyze(image, "#397FE7")).matched)
        } finally { image.recycle() }
    }

    @Test fun adjacentHueAndGrayColorCastDoNotReportSuccess() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        try {
            val analyzer = PhotoColorAnalyzer()
            image.eraseColor(Color.HSVToColor(floatArrayOf(190f, .8f, .7f)))
            assertFalse(requireNotNull(analyzer.analyze(image, "#397FE7")).matched)
            image.eraseColor(Color.HSVToColor(floatArrayOf(216f, .2f, .9f)))
            assertFalse(requireNotNull(analyzer.analyze(image, "#397FE7")).matched)
        } finally { image.recycle() }
    }

}
