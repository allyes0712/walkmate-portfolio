package com.example.chatagent.feature.history

import androidx.compose.ui.graphics.Color
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.util.getPrimaryClusterColor
import com.example.chatagent.feature.history.presentation.map.util.resolveMarkerColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryMarkerPinColorTest {

    private val defaultThemeColor = Color(0xFF79AE6F)

    @Test
    fun testSingleRecordReturnsSingleColor() {
        val records = listOf(
            HistoryItem(id = "1", accentColorHex = "#FF5722")
        )
        val colors = resolveMarkerColors(records, defaultThemeColor)
        assertEquals(2, colors.size)
        assertEquals(colors[0], colors[1])
        assertEquals(Color(0xFFFF5722), colors[0])
    }

    @Test
    fun testMultipleRecordsWithDifferentColorsReturnsGradient() {
        val records = listOf(
            HistoryItem(id = "1", accentColorHex = "#FF5722"),
            HistoryItem(id = "2", accentColorHex = "#2196F3"),
            HistoryItem(id = "3", accentColorHex = "#4CAF50")
        )
        val colors = resolveMarkerColors(records, defaultThemeColor)
        assertEquals(3, colors.size)
        assertEquals(Color(0xFFFF5722), colors[0])
        assertEquals(Color(0xFF2196F3), colors[1])
        assertEquals(Color(0xFF4CAF50), colors[2])
    }

    @Test
    fun testMultipleRecordsWithSameColorReturnsToneGradient() {
        val records = listOf(
            HistoryItem(id = "1", accentColorHex = "#2196F3"),
            HistoryItem(id = "2", accentColorHex = "#2196F3")
        )
        val colors = resolveMarkerColors(records, defaultThemeColor)
        assertEquals(2, colors.size)
        // Check that first color is lighter than base color
        val baseColor = Color(0xFF2196F3)
        assertEquals(baseColor, colors[1])
        assertTrue(colors[0].red > baseColor.red || colors[0].green > baseColor.green || colors[0].blue > baseColor.blue)
    }

    @Test
    fun testGetPrimaryClusterColor() {
        val records = listOf(
            HistoryItem(id = "1", accentColorHex = "#FF9800"),
            HistoryItem(id = "2", accentColorHex = "#9C27B0")
        )
        val primary = getPrimaryClusterColor(records, defaultThemeColor)
        assertEquals(Color(0xFFFF9800), primary)
    }
}
