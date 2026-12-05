package com.example.chatagent.feature.game.shop

import android.app.Application
import android.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.platform.rendering3d.scene.GardenSignpostTextures
import com.walkmate.R
import org.junit.Assert.*
import org.junit.Test

class GardenSignpostFontTest {
    @Test fun legacyAssetSelectionsResolveToPackagedFonts() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val files = AppFonts.available(app)
        val expected = mapOf(
            "DungGeunMo.otf" to "dunggeunmo.ttf",
            "GowunBatang-Regular.ttf" to "gowun_batang_regular.ttf",
            "PretendardVariable.ttf" to "pretendard_variable.ttf",
            "온글잎 박다현체.ttf" to "ongeulip_park_dahyun.ttf",
            "온글잎 콘콘체.ttf" to "ongeulip_concon.ttf"
        )
        expected.forEach { (old, current) -> assertEquals(current, AppFonts.resolveSelection(files, old)) }
    }

    @Test fun selectedFontsProduceDifferentInkOnBothFacesWithoutCoveringThePeg() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val pixel = requireNotNull(ResourcesCompat.getFont(app, R.font.dunggeunmo))
        val serif = requireNotNull(ResourcesCompat.getFont(app, R.font.gowun_batang_regular))
        for (upper in listOf(true, false)) {
            val first = GardenSignpostTextures.createAtlas(pixel, upper)
            val second = GardenSignpostTextures.createAtlas(serif, upper)
            try {
                assertFalse(first.sameAs(second))
                val minX = if (upper) -.3023254871f else -.3499841690f
                for (side in 0..1) {
                    val u = (.012f - minX) / .6523094177f
                    val peg = ((side + if (side == 0) u else 1f - u) * 1024).toInt()
                    for (bitmap in listOf(first, second)) {
                        var ink = 0
                        for (x in side * 1024 until (side + 1) * 1024)
                            for (y in 160..350) if (bitmap.getPixel(x, y) != Color.WHITE) ink++
                        assertTrue("Each face must contain lettering", ink > 1000)
                        for (x in peg - 20..peg + 20)
                            for (y in 160..350) assertEquals("Leave the wooden peg clear", Color.WHITE, bitmap.getPixel(x, y))
                        assertEquals(Color.WHITE, bitmap.getPixel(side * 1024 + 1, 1))
                    }
                }
            } finally {
                first.recycle()
                second.recycle()
            }
        }
    }
}
