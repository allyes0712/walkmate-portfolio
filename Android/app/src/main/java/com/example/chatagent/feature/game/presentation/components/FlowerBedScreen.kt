package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.FlowerBedDragLayout
import com.example.chatagent.feature.game.presentation.FlowerBedDragSource
import com.example.chatagent.feature.game.presentation.GardenPlantLabels
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowerBedScreen(viewModel: MergeGardenViewModel, layout: FlowerBedDragLayout,
    selectedBed: Int?, dragged: FlowerBedDragSource?,
    onTapBed: (Int) -> Unit, onStore: () -> Unit, modifier: Modifier = Modifier,
    onHarvest: () -> Unit = {}) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val garden = viewModel.garden
    val selected = selectedBed?.let { garden.flowerBed.slots.getOrNull(it) }
    Column(modifier.fillMaxWidth()
        .onGloballyPositioned { layout.viewport = it.boundsInRoot() }.verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 16.dp).testTag("flowerBedScreen"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(Modifier.fillMaxWidth().aspectRatio(1f).testTag("flowerBedContainer"),
            shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Color(0xFF202420)) {
            Column(Modifier.fillMaxSize().padding(12.dp).drawBehind {
                val rowHeight = size.height / FlowerBed.SIDE
                repeat(FlowerBed.SIDE) { row ->
                    val y = rowHeight * (row + .91f)
                    drawRoundRect(Color(0xFFD5B995), Offset(4.dp.toPx(), y),
                        Size(size.width - 8.dp.toPx(), 5.dp.toPx()), CornerRadius(2.dp.toPx()))
                    drawRoundRect(Color(0xFFF0DEC4), Offset(4.dp.toPx(), y),
                        Size(size.width - 8.dp.toPx(), 2.dp.toPx()), CornerRadius(2.dp.toPx()))
                }
            }) {
                repeat(FlowerBed.SIDE) { row ->
                    Row(Modifier.weight(1f)) {
                        repeat(FlowerBed.SIDE) { column ->
                            val index = row * FlowerBed.SIDE + column
                            DisposableEffect(index) { onDispose { layout.cells.remove(index) } }
                            FlowerPot(garden.flowerBed.slots[index]?.plant, selectedBed == index,
                                dragged == FlowerBedDragSource(index, false), "flowerBedCell$index",
                                Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { layout.cells[index] = it.boundsInRoot() }) {
                                onTapBed(index)
                            }
                        }
                    }
                }
            }
        }
        if (selected != null) {
            val status = if (selected.mature) {
                val index = requireNotNull(selectedBed)
                val due = garden.flowerBed.breedingDeadlines.filterKeys { it / FlowerBed.CAPACITY == index || it % FlowerBed.CAPACITY == index }.values.minOrNull()
                if (due == null) "최종 단계 · 교배 대기"
                else "최종 단계 · 다음 교배까지 ${minutesRemaining(due, now)}분"
            } else "${selected.plant.level}단계 · 다음 성장까지 ${minutesRemaining(selected.stageStartedAtMillis + FlowerBed.growthDurationMillis(selected.plant.level), now)}분"
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(GardenPlantLabels.kindNames[selected.plant.kind], style = MaterialTheme.typography.titleSmall)
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (selected.plant.canHarvest) {
                            Button(onClick = onHarvest, modifier = Modifier.heightIn(min = 48.dp).testTag("harvestFlowerBedPlant")) {
                                Text("재화 수확")
                            }
                        }
                        OutlinedButton(onClick = onStore,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("storeFlowerBedPlant")) { Text("창고로 보내기") }
                    }
                }
            }
        }
    }
}

private fun minutesRemaining(deadline: Long, now: Long) = ((deadline - now).coerceAtLeast(0) + 59_999) / 60_000

