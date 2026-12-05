package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.GardenItem
import com.example.chatagent.feature.game.domain.GardenDecoration
import com.example.chatagent.feature.game.domain.canResizeInField

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GardenFieldActions(item: GardenItem, error: String?, onResize: (Int) -> Unit,
    onRotate: () -> Unit, onMove: () -> Unit, onStore: () -> Unit, onHarvest: () -> Unit, onDismiss: () -> Unit,
    onSell: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.canResizeInField) {
                TextButton(onClick = { onResize(-10) }, enabled = item.appearance.scalePercent > 50,
                    modifier = Modifier.testTag("shrinkFieldItem")) { Text("크기 −") }
                Text("${item.appearance.scalePercent}%", Modifier.padding(horizontal = 8.dp, vertical = 14.dp))
                TextButton(onClick = { onResize(10) }, enabled = item.appearance.scalePercent < 150,
                    modifier = Modifier.testTag("enlargeFieldItem")) { Text("크기 +") }
            }
            TextButton(onClick = onRotate, modifier = Modifier.testTag("rotateFieldItem")) { Text("시계방향 90°") }
        }
        if (error != null) Text(error, Modifier.padding(8.dp), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onMove) { Text("옮기기") }
            TextButton(onClick = onStore) { Text("창고로 보내기") }
            if (item.canHarvest) TextButton(onClick = onHarvest) { Text("재화 수확") }
            if (item is GardenDecoration) {
                TextButton(onClick = onSell, modifier = Modifier.testTag("sellFieldItem")) { Text("판매하기") }
            }
            TextButton(onClick = onDismiss) { Text("취소") }
        }
        if (item is GardenDecoration) {
            Text("판매 시 나무 ${item.spec.woodCost / 2} · 꽃 ${item.spec.flowerCost / 2} 반환 (구매가의 50%)",
                Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}
