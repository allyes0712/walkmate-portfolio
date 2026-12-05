package com.example.chatagent.feature.game.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.GardenDragLayout
import com.example.chatagent.designsystem.components.TopControlIconButton

@Composable
internal fun GardenWarehouse(garden: MergeGarden, selection: GardenLocation?, dragged: GardenLocation?,
    layout: GardenDragLayout, onTap: (GardenLocation) -> Unit,
    expanded: Boolean, onHarvest: (Int) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(selection) {
        (selection as? GardenLocation.Warehouse)?.let { page = it.index / 6 }
    }
    val pages = (garden.warehouse.size + 5) / 6
    val visiblePage = page.coerceIn(0, pages - 1)
    SideEffect {
        layout.onWarehouseSwipe = if (expanded && pages > 1) { direction ->
            page = (visiblePage + direction).coerceIn(0, pages - 1)
        } else null
    }
    DisposableEffect(layout) { onDispose { layout.onWarehouseSwipe = null } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedVisibility(visible = expanded,
            enter = expandVertically(expandFrom = Alignment.Top),
            exit = shrinkVertically(shrinkTowards = Alignment.Top)) {
            DisposableEffect(layout) { onDispose { layout.warehousePanel = Rect.Zero } }
            Surface(modifier = Modifier.padding(vertical = 4.dp)
                .onGloballyPositioned { layout.warehousePanel = it.boundsInRoot() },
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.76f),
                shape = RoundedCornerShape(16.dp), tonalElevation = 0.dp) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp).testTag("warehousePanel")) {
                    Row(Modifier.fillMaxWidth().aspectRatio(6f)) {
                        repeat(6) { column ->
                            val index = visiblePage * 6 + column
                            if (index < garden.warehouse.size) {
                                val location = GardenLocation.Warehouse(index)
                                DisposableEffect(index) { onDispose { layout.warehouse.remove(index) } }
                                GardenItemSlot(garden.warehouse[index], selection == location, dragged == location,
                                    "warehouseSlot$index", Modifier.weight(1f).fillMaxHeight()
                                        .onGloballyPositioned { layout.warehouse[index] = it.boundsInRoot() },
                                    onClick = { onTap(location) })
                            } else Spacer(Modifier.weight(1f))
                        }
                    }
                    val selected = selection as? GardenLocation.Warehouse
                    val canHarvestSelected = selected != null && selected.index / 6 == visiblePage &&
                        garden.warehouse.getOrNull(selected.index)?.canHarvest == true && dragged == null
                    Box(Modifier.fillMaxWidth().height(if (canHarvestSelected) 48.dp else 24.dp)) {
                        Row(Modifier.align(Alignment.Center)
                            .semantics { contentDescription = "창고 ${visiblePage + 1}/$pages 페이지" },
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            repeat(pages) { index ->
                                Box(Modifier.size(if (index == visiblePage) 8.dp else 6.dp)
                                    .background(if (index == visiblePage) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f), CircleShape)
                                    .testTag("warehousePageIndicator$index"))
                        }
                        }
                        if (canHarvestSelected) {
                            IconButton(onClick = { onHarvest(selected.index) },
                                modifier = Modifier.align(Alignment.CenterEnd).size(40.dp).testTag("harvestWarehousePlant")) {
                                Icon(Icons.Outlined.ContentCut, contentDescription = "선택한 식물 수확하기",
                                    modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GardenWarehouseToggle(garden: MergeGarden, dragged: GardenLocation?,
    layout: GardenDragLayout, expanded: Boolean, containerAlpha: Float = 1f, onToggle: () -> Unit) {
    val occupied = garden.warehouse.count { it != null }
    val full = occupied == garden.warehouse.size
    val canStore = !full || dragged is GardenLocation.Warehouse
    DisposableEffect(layout) { onDispose { layout.warehouseIcon = Rect.Zero } }
            BadgedBox(badge = { Badge(containerColor = Color.White, contentColor = Color(0xFF202420)) { Text("$occupied") } }) {
                TopControlIconButton(Icons.Outlined.Inventory2, if (expanded) "창고 접기" else "창고 펼치기", onToggle,
                    modifier = Modifier.testTag("warehouseToggle")
                        .onGloballyPositioned { layout.warehouseIcon = it.boundsInRoot() }
                        .semantics { stateDescription = if (full) "창고가 가득 찼어요" else "$occupied/${garden.warehouse.size} 보관 중" }
                        .border(if (layout.warehouseHovered) 2.dp else 0.dp,
                            if (layout.warehouseHovered) Color(0xFFE8DDA2) else Color.Transparent, RoundedCornerShape(12.dp)),
                    tint = if (layout.warehouseHovered && !canStore) Color(0xFFAD4F43)
                        else if (layout.warehouseHovered) Color(0xFF3C7047)
                        else MaterialTheme.colorScheme.secondary,
                    containerAlpha = containerAlpha)
            }
}

@Composable
internal fun GardenItemSlot(item: GardenItem?, selected: Boolean, hidden: Boolean, tag: String,
    modifier: Modifier = Modifier, backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    wiggleEvent: Int = 0, onClick: () -> Unit) {
    val angle = remember { Animatable(0f) }
    var lastWiggle by remember { mutableIntStateOf(wiggleEvent) }
    LaunchedEffect(wiggleEvent, hidden) {
        angle.snapTo(0f)
        val newTap = wiggleEvent != lastWiggle
        lastWiggle = wiggleEvent
        if (newTap && wiggleEvent > 0 && !hidden) {
            for (target in listOf(7f, -5f, 3f, -1.5f, 0f)) angle.animateTo(target, tween(75))
        }
    }
    val fullyMerged = item is GardenPlant && item.level == MergeGarden.maxLevel(item.kind)
    val iconModifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.value }
    Box(modifier.padding(3.dp).background(backgroundColor, RoundedCornerShape(12.dp))
        .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
        .testTag(tag).semantics {
            contentDescription = when (item) {
                null -> "빈 칸"
                is GardenDecoration -> item.spec.name
                is GardenPlant -> if (item.level == -1) "씨앗" else "${item.level}단계 식물"
            }
            if (fullyMerged) stateDescription = "최종 단계 · 더 합칠 수 없어요"
            onClick { onClick(); true }
        }) {
        if (item is GardenDecoration && !hidden) GardenDecorationPreview(item.spec, iconModifier)
        if (item is GardenPlant && !hidden) {
            GardenPlantIcon(item, iconModifier.padding(4.dp))
        }
        if (fullyMerged && !hidden) {
            Icon(Icons.Filled.Star, contentDescription = "최종 단계",
                tint = Color(0xFFE3AD36), modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(4.dp).size(14.dp).testTag("${tag}MaxLevel"))
        }
    }
}
