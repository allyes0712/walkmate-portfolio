package com.example.chatagent.feature.game.presentation

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.GardenLocation
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.feature.game.presentation.components.GardenPlantIcon
import kotlin.math.roundToInt
import kotlin.math.abs

internal data class FlowerBedDragSource(val index: Int, val warehouse: Boolean)
internal class FlowerBedDragLayout {
    var viewport = Rect.Zero
    val cells = mutableMapOf<Int, Rect>()
}

/** A single pointer owner lets a drag cross the shared warehouse and flower bed. */
@Composable
internal fun FlowerBedDragSurface(viewModel: MergeGardenViewModel, warehouse: GardenDragLayout,
    bed: FlowerBedDragLayout, onTap: (FlowerBedDragSource) -> Unit,
    onClearSelection: () -> Unit,
    onDrop: (FlowerBedDragSource, FlowerBedDragSource?, Boolean) -> Boolean,
    modifier: Modifier = Modifier, hapticsEnabled: Boolean = true,
    content: @Composable BoxScope.(FlowerBedDragSource?) -> Unit) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var dragged by remember { mutableStateOf<FlowerBedDragSource?>(null) }
    var position by remember { mutableStateOf(Offset.Zero) }
    var carried by remember { mutableStateOf<GardenPlant?>(null) }
    val tap by rememberUpdatedState(onTap)
    val clearSelection by rememberUpdatedState(onClearSelection)
    val drop by rememberUpdatedState(onDrop)
    val haptic = LocalHapticFeedback.current
    val vibrate by rememberUpdatedState(hapticsEnabled)
    fun location(point: Offset): FlowerBedDragSource? {
        if (warehouse.warehouseIcon.contains(point)) return null
        if (warehouse.warehousePanel.contains(point)) {
            return warehouse.warehouse.entries.firstOrNull { it.value.contains(point) }
                ?.let { FlowerBedDragSource(it.key, true) }
        }
        return if (bed.viewport.contains(point)) bed.cells.entries.firstOrNull { it.value.contains(point) }
            ?.let { FlowerBedDragSource(it.key, false) } else null
    }
    Box(modifier.testTag("flowerBedDragSurface").onGloballyPositioned { origin = it.boundsInRoot().topLeft }
        .pointerInput(warehouse, bed) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val start = down.position + origin
                val warehouseSwipeCandidate = warehouse.warehousePanel.contains(start) && warehouse.onWarehouseSwipe != null
                val source = location(start)
                if (source == null && !warehouseSwipeCandidate) return@awaitEachGesture
                val item = if (source?.warehouse == true) viewModel.garden.warehouse.getOrNull(source.index) as? GardenPlant
                    else source?.let { viewModel.garden.flowerBed.slots.getOrNull(it.index)?.plant }
                val plant = item?.takeIf { it.kind != MergeGarden.GRASS }
                if (plant != null) down.consume()
                var moved = false
                var tapped = false
                var warehouseSwiping = false
                var dragAllowed = source?.warehouse == true
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        // Android cancellation arrives as an already-consumed synthetic release.
                        if (change.isConsumed) break
                        position = change.position + origin
                        if (!change.pressed) {
                            if (warehouseSwiping) {
                                change.consume()
                                val deltaX = change.position.x - down.position.x
                                if (abs(deltaX) > viewConfiguration.touchSlop * 3) {
                                    warehouse.onWarehouseSwipe?.invoke(if (deltaX < 0f) 1 else -1)
                                }
                                break
                            }
                            if (source == null) break
                        }
                        if (warehouseSwiping) {
                            change.consume()
                            continue
                        }
                        if (!moved && change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                            dragAllowed = true
                        }
                        if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            val delta = change.position - down.position
                            if (warehouseSwipeCandidate &&
                                change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                                abs(delta.x) > abs(delta.y)) {
                                warehouseSwiping = true
                                change.consume()
                                continue
                            }
                            if (plant != null && dragAllowed) {
                                if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragged = source
                                carried = plant
                                warehouse.draggedLocation = source?.takeIf { it.warehouse }?.let { GardenLocation.Warehouse(it.index) }
                            }
                        }
                        if (plant != null) change.consume()
                        warehouse.warehouseHovered = dragged != null && (warehouse.warehouseIcon.contains(position) || warehouse.warehousePanel.contains(position))
                        if (!change.pressed) {
                            change.consume()
                            if (dragged != null && source != null) drop(source, location(position), warehouse.warehouseIcon.contains(position) || warehouse.warehousePanel.contains(position))
                            else if (source != null && !moved && change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                                tapped = true
                                if (plant != null && vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                tap(source)
                            }
                            break
                        }
                    }
                } finally {
                    if (!tapped && (source != null || warehouseSwiping)) clearSelection()
                    dragged = null
                    carried = null
                    warehouse.draggedLocation = null
                    warehouse.warehouseHovered = false
                }
            }
        }) {
        content(dragged)
        carried?.let { plant ->
            GardenPlantIcon(plant, Modifier.offset { IntOffset((position.x - origin.x).roundToInt(), (position.y - origin.y).roundToInt()) }
                .offset((-36).dp, (-36).dp).size(72.dp).testTag("flowerBedDragPreview"))
        }
    }
}
