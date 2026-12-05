package com.example.chatagent.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Shared visual contract for content cards, not dialogs, chips or chat bubbles. */
object AppCardDefaults {
    val Shape = RoundedCornerShape(12.dp)
    val InsetShape = RoundedCornerShape(8.dp)
    val ContentPadding = 16.dp
    val Elevation = 3.dp
    val InsetElevation = 1.dp

    fun containerColor(scheme: ColorScheme, selected: Boolean = false, inset: Boolean = false) = when {
        selected -> scheme.primaryContainer
        inset -> scheme.surfaceContainerLow
        else -> scheme.surfaceContainer
    }

    fun border(scheme: ColorScheme, selected: Boolean = false): BorderStroke? =
        if (selected) BorderStroke(1.dp, scheme.primary) else null

    @Composable fun color(selected: Boolean = false, inset: Boolean = false) =
        containerColor(MaterialTheme.colorScheme, selected, inset)

    @Composable fun border(selected: Boolean = false) = border(MaterialTheme.colorScheme, selected)

    @Composable fun colors(selected: Boolean = false, inset: Boolean = false) = CardDefaults.cardColors(
        containerColor = color(selected, inset),
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = color(selected, inset),
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    @Composable fun elevation() = CardDefaults.cardElevation(
        defaultElevation = Elevation, pressedElevation = Elevation, focusedElevation = Elevation,
        hoveredElevation = Elevation, draggedElevation = Elevation, disabledElevation = Elevation
    )
}
