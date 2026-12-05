package com.example.chatagent.feature.walking.presentation

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

@Composable
internal fun BoxScope.RouteCoordinateAddButton(
    selection: RouteMemoEditorTarget?,
    onAdd: (RouteMemoEditorTarget) -> Unit
) {
    if (selection == null) return
    SmallFloatingActionButton(
        onClick = { onAdd(selection) },
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 20.dp)
            .size(48.dp).zIndex(20f),
        shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
    ) {
        Icon(Icons.Default.Add, contentDescription = "선택한 경로 좌표에 메모 추가")
    }
}
