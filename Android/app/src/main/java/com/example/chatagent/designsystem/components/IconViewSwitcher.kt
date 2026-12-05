package com.example.chatagent.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
fun <T> IconViewSwitcher(
    currentView: T,
    onViewSelected: (T) -> Unit,
    views: List<T>,
    label: (T) -> String,
    icon: (T) -> ImageVector,
    modifier: Modifier = Modifier,
    iconTint: Color = MaterialTheme.colorScheme.secondary
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        TopControlIconButton(
            icon = icon(currentView),
            contentDescription = "뷰 선택: ${label(currentView)}",
            onClick = { expanded = true },
            tint = iconTint
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                views.forEach { view ->
                    val selected = view == currentView
                    IconButton(
                        onClick = {
                            expanded = false
                            onViewSelected(view)
                        },
                        modifier = Modifier.background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            RoundedCornerShape(12.dp)
                        )
                    ) {
                        Icon(
                            icon(view),
                            contentDescription = if (selected) "${label(view)}, 선택됨" else label(view),
                            tint = iconTint
                        )
                    }
                }
            }
        }
    }
}
