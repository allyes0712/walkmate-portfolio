package com.example.chatagent.designsystem

import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.designsystem.theme.AppTextSize
import org.junit.Assert.assertEquals
import org.junit.Test

class AppFontSelectionTest {
    @Test fun listsOnlyFontsInStableOrder() {
        assertEquals(listOf("a.OTF", "b.ttf"), AppFonts.fontFiles(listOf("README.md", "b.ttf", "a.OTF")))
    }
    @Test fun systemFontIsTheDefault() {
        assertEquals("", AppFonts.resolveSelection(listOf("app_font.ttf", "app_font.otf"), null))
    }
    @Test fun savedSelectionWinsAndMissingSelectionFallsBack() {
        assertEquals("b.ttf", AppFonts.resolveSelection(listOf("a.otf", "b.ttf"), "b.ttf"))
        assertEquals("", AppFonts.resolveSelection(listOf("a.otf"), "missing.ttf"))
        assertEquals("", AppFonts.resolveSelection(listOf("a.otf"), ""))
        assertEquals("", AppFonts.resolveSelection(emptyList(), null))
    }

    @Test fun textSizeSelectionRestoresSafely() {
        assertEquals(AppTextSize.VERY_SMALL, AppFonts.resolveTextSize("very_small"))
        assertEquals(AppTextSize.SMALL, AppFonts.resolveTextSize("small"))
        assertEquals(AppTextSize.LARGE, AppFonts.resolveTextSize("large"))
        assertEquals(AppTextSize.VERY_LARGE, AppFonts.resolveTextSize("very_large"))
        assertEquals(AppTextSize.NORMAL, AppFonts.resolveTextSize("unknown"))
        assertEquals(AppTextSize.NORMAL, AppFonts.resolveTextSize(null))
    }
}
