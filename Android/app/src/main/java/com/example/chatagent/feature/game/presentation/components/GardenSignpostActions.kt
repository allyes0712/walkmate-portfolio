package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GardenSignpostActions(scalePercent: Int, error: String?, onResize: (Int) -> Unit,
    onMove: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("표지판", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = { onResize(-10) }, enabled = scalePercent > 50,
                modifier = Modifier.testTag("shrinkSignpost")) { Text("크기 −") }
            Text("${scalePercent}%", Modifier.padding(horizontal = 8.dp, vertical = 14.dp))
            TextButton(onClick = { onResize(10) }, enabled = scalePercent < 150,
                modifier = Modifier.testTag("enlargeSignpost")) { Text("크기 +") }
        }
        if (error != null) Text(error, Modifier.padding(8.dp), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick = onMove) { Text("옮기기") }
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    }
}
