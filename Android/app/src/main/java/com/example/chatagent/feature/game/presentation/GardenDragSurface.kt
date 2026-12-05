package com.example.chatagent.feature.game.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.atan2
import kotlin.math.abs
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import com.example.chatagent.feature.game.presentation.components.rememberDecorationBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.components.GardenPlantIcon
import com.example.chatagent.capability.garden.scene.GardenScene

/** All bounds share Compose-root coordinates, allowing one gesture to cross container boundaries. */
internal class GardenDragLayout {
    var origin = Offset.Zero
    var board = Rect.Zero
    var field = Rect.Zero
    var header = Rect.Zero
    var warehouseIcon = Rect.Zero
    var flowerBedIcon = Rect.Zero
    var warehousePanel = Rect.Zero
    var onWarehouseSwipe: ((Int) -> Unit)? = null
    var fieldActions = Rect.Zero
    var cameraButton = Rect.Zero
    var warehouseHovered by mutableStateOf(false)
    var flowerBedHovered by mutableStateOf(false)
    var draggedLocation by mutableStateOf<GardenLocation?>(null)
    val warehouse = mutableMapOf<Int, Rect>()
    fun isField(point: Offset): Boolean = field.contains(point) && !header.contains(point) &&
        !warehouseIcon.contains(point) && !flowerBedIcon.contains(point) && !warehousePanel.contains(point) &&
        !fieldActions.contains(point) && !cameraButton.contains(point)

    fun location(point: Offset, playing: Boolean, scene: GardenScene?): GardenLocation? {
        if (warehouseIcon.contains(point) || flowerBedIcon.contains(point)) return null
        warehouse.entries.firstOrNull { it.value.contains(point) }?.let { return GardenLocation.Warehouse(it.key) }
        if (playing && board.contains(point)) {
            val column = ((point.x - board.left) / board.width * MergeGarden.SIDE).toInt()
            val row = ((point.y - board.top) / board.height * MergeGarden.SIDE).toInt()
            val index = row * MergeGarden.SIDE + column
            return index.takeIf { it in 0 until MergeGarden.PLOT_COUNT }?.let(GardenLocation::Board)
        }
        if (!playing && isField(point)) {
            val index = requireNotNull(scene).plotAtScreen(point.x - field.left, point.y - field.top, -1)
            if (index >= 0) return GardenLocation.Field(index)
        }
        return null
    }
    fun world(point: Offset, scene: GardenScene, item: GardenItem? = null): FieldPosition? {
        val table = if (GardenTabletop.accepts(item)) scene.tableAtScreen(point.x - field.left, point.y - field.top) else null
        val world = table ?: scene.groundAtScreen(point.x - field.left, point.y - field.top) ?: return null
        return FieldPosition(world[0], world[1])
    }
    fun dragWorld(point: Offset, scene: GardenScene, sourcePosition: FieldPosition?, start: Offset, item: GardenItem? = null): FieldPosition? {
        if (GardenTabletop.accepts(item)) scene.tableAtScreen(point.x - field.left, point.y - field.top)?.let {
            return FieldPosition(it[0], it[1])
        }
        if (sourcePosition == null) return world(point, scene, item)
        val delta = point - start
        val world = scene.dragGround(sourcePosition.x, sourcePosition.z, delta.x, delta.y)
        return FieldPosition(world[0], world[1])
    }
}

@Composable
internal fun GardenDragSurface(viewModel: MergeGardenViewModel, scene: GardenScene?, layout: GardenDragLayout,
    modifier: Modifier = Modifier, hapticsEnabled: Boolean = true, onRabbitTap: () -> Unit = {},
    enabled: Boolean = true,
    isGameBoard: Boolean = false,
    content: @Composable BoxScope.(GardenLocation?) -> Unit) {
    require(isGameBoard || scene != null) { "Field gestures require a garden scene" }
    var dragged by remember { mutableStateOf<GardenLocation?>(null) }
    var position by remember { mutableStateOf(Offset.Zero) }
    var dragOrigin by remember { mutableStateOf<FieldPosition?>(null) }
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    val playing by rememberUpdatedState(isGameBoard)
    val rabbitTap by rememberUpdatedState(onRabbitTap)
    val haptic = LocalHapticFeedback.current
    val vibrate by rememberUpdatedState(hapticsEnabled)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var gestureEpoch by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle, scene, enabled) {
        fun cancel() {
            if (dragged != null) viewModel.cancelDrag()
            dragged = null
            layout.draggedLocation = null
            layout.warehouseHovered = false
            layout.flowerBedHovered = false
            viewModel.dismissFieldActions()
            scene?.finishDrag(false)
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) { cancel(); gestureEpoch++ }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); cancel() }
    }
    Box(modifier.testTag("gardenDragSurface").onGloballyPositioned { layout.origin = it.boundsInRoot().topLeft }
        .pointerInput(playing, gestureEpoch, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                val start = down.position + layout.origin
                val source = layout.location(start, playing, scene)
                val sourcePosition = if (source == GardenLocation.Signpost) viewModel.garden.field.signpostPosition
                    else (source as? GardenLocation.Field)?.let { viewModel.garden.field.positions[it.index] }
                val fieldObject = source is GardenLocation.Field || source == GardenLocation.Signpost
                val onField = !playing && layout.isField(start)
                val warehouseSwipeCandidate = layout.warehousePanel.contains(start) && layout.onWarehouseSwipe != null
                if (source == null && !onField && !warehouseSwipeCandidate) return@awaitEachGesture
                if (source != null || onField) down.consume()
                var moved = false
                var tapped = false
                var completed = false
                var cameraGesture = false
                var singleFingerPan = false
                var warehouseSwiping = false
                val moveArmed = (source is GardenLocation.Field && viewModel.movingField == source.index) ||
                    (source == GardenLocation.Signpost && viewModel.movingSignpost)
                var longPressed = moveArmed
                var lastUptime = down.uptimeMillis
                fun armField() {
                    if (warehouseSwipeCandidate) {
                        longPressed = true
                        return
                    }
                    if (fieldObject) {
                        longPressed = true
                        if (source == GardenLocation.Signpost) viewModel.showSignpostActions()
                        else viewModel.showFieldActions((source as GardenLocation.Field).index)
                        if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                try {
                    while (true) {
                        val awaitingHold = (fieldObject || warehouseSwipeCandidate) && !longPressed && !moved && !cameraGesture
                        val remaining = viewConfiguration.longPressTimeoutMillis - (lastUptime - down.uptimeMillis)
                        val event = if (awaitingHold) withTimeoutOrNull(remaining.coerceAtLeast(1)) { awaitPointerEvent() }
                            else awaitPointerEvent()
                        if (event == null) { armField(); continue }
                        val pressed = event.changes.filter { it.pressed }
                        if (event.changes.size > 2) break
                        if (onField && pressed.size == 2) {
                            singleFingerPan = false
                            if (pressed.any { it.isConsumed } || (!cameraGesture && pressed.any { !layout.isField(it.position + layout.origin) })) break
                            if (!cameraGesture) {
                                if (dragged != null) viewModel.cancelDrag()
                                scene?.finishDrag(false)
                                dragged = null
                                cameraGesture = true
                                moved = true
                                viewModel.orbitCamera(0f, 0f)
                            }
                            if (pressed.all { it.previousPressed }) {
                                val a = pressed[0]; val b = pressed[1]
                                val pan = ((a.position + b.position) - (a.previousPosition + b.previousPosition)) / 2f
                                val before = b.previousPosition - a.previousPosition
                                val after = b.position - a.position
                                var twist = Math.toDegrees((atan2(after.y, after.x) - atan2(before.y, before.x)).toDouble()).toFloat()
                                if (twist > 180) twist -= 360
                                if (twist < -180) twist += 360
                                val zoomScale = if (before.getDistance() > 8f && after.getDistance() > 8f)
                                    after.getDistance() / before.getDistance() else 1f
                                viewModel.orbitCamera(-pan.x / layout.field.width * 180f + twist,
                                    pan.y / layout.field.height * 120f, zoomScale)
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        if (cameraGesture) {
                            if (singleFingerPan && pressed.size == 1) {
                                val change = pressed.single()
                                if (change.isConsumed) break
                                val delta = change.position - change.previousPosition
                                val movement = requireNotNull(scene).panGround(delta.x, delta.y)
                                viewModel.panCamera(movement[0], movement[1])
                            }
                            event.changes.forEach { it.consume() }
                            if (pressed.isEmpty()) break
                            continue // Lifting one finger must never become a plant drop or tap.
                        }
                        if (event.changes.size != 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        lastUptime = change.uptimeMillis
                        position = change.position + layout.origin
                        if (awaitingHold && lastUptime - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) armField()
                        if (!change.pressed) {
                            if (source == null && !warehouseSwiping) break
                            change.consume()
                            if (warehouseSwiping) {
                                val deltaX = change.position.x - down.position.x
                                if (abs(deltaX) > viewConfiguration.touchSlop * 3) {
                                    layout.onWarehouseSwipe?.invoke(if (deltaX < 0f) 1 else -1)
                                }
                                break
                            }
                            val from = dragged
                            if (from != null) {
                                val target = layout.location(position, playing, scene)
                                val onWarehouse = layout.warehouseIcon.contains(position)
                                val onFlowerBed = layout.flowerBedIcon.contains(position)
                                val accepted = if (onFlowerBed) viewModel.storeFlowerInBed(from)
                                else if (onWarehouse) viewModel.storeInWarehouse(from)
                                else if (target is GardenLocation.Warehouse) viewModel.transfer(from, target)
                                else if (!playing && layout.isField(position)) {
                                    layout.dragWorld(position, requireNotNull(scene), sourcePosition, start, source?.let(viewModel.garden::itemAt))?.let { viewModel.placeInField(from, it) } ?: false
                                } else if (target != null) viewModel.transfer(from, target) else false
                                scene?.finishDrag(accepted)
                                if (!accepted && !onWarehouse && !onFlowerBed && ((target == null && (playing || !layout.isField(position))) ||
                                        (!playing && layout.isField(position) && layout.dragWorld(position, requireNotNull(scene), sourcePosition, start, source?.let(viewModel.garden::itemAt)) == null))) viewModel.cancelDrag()
                                completed = true
                            } else if (!moved && (!longPressed || moveArmed) &&
                                change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                                tapped = true
                                scene?.noteTap()
                                if (onField) {
                                    val placing = viewModel.selection is GardenLocation.Warehouse || viewModel.movingField != null || viewModel.movingSignpost
                                    if (!placing && requireNotNull(scene).tapRabbitAtScreen(position.x - layout.field.left, position.y - layout.field.top)) {
                                        rabbitTap()
                                    } else {
                                        if (!placing && source == null) requireNotNull(scene).moveCharacterToGroundAtScreen(
                                            position.x - layout.field.left, position.y - layout.field.top)
                                        if (!placing) (source as? GardenLocation.Field)?.let { requireNotNull(scene).tapPlant(it.index) }
                                        val world = layout.world(position, requireNotNull(scene), viewModel.selection?.let(viewModel.garden::itemAt))
                                        if (world != null) viewModel.tapField(world, (source as? GardenLocation.Field)?.index ?: -1)
                                        else source?.let(viewModel::select)
                                    }
                                }
                                else source?.let {
                                    if (vibrate && viewModel.selection == null && viewModel.garden.itemAt(it) is GardenPlant)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.select(it)
                                }
                            }
                            break
                        }
                        if (warehouseSwiping) {
                            change.consume()
                            continue
                        }
                        if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            moved = true
                            val delta = change.position - down.position
                            if (warehouseSwipeCandidate && !longPressed && abs(delta.x) > abs(delta.y)) {
                                warehouseSwiping = true
                                change.consume()
                                continue
                            }
                            if (onField && !longPressed) {
                                cameraGesture = true
                                singleFingerPan = true
                                val movement = requireNotNull(scene).panGround(delta.x, delta.y)
                                viewModel.panCamera(movement[0], movement[1])
                                change.consume()
                                continue
                            }
                            if (source != null && (!fieldObject || longPressed) && viewModel.beginTransfer(source)) {
                                if (vibrate && viewModel.garden.itemAt(source) is GardenPlant)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragOrigin = sourcePosition
                                dragStart = start
                                dragged = source
                                layout.draggedLocation = source
                            }
                        }
                        (dragged as? GardenLocation.Field)?.takeIf { layout.isField(position) }?.let {
                            layout.dragWorld(position, requireNotNull(scene), sourcePosition, start, source?.let(viewModel.garden::itemAt))?.let { world ->
                                requireNotNull(scene).dragPlantTo(it.index, world.x, world.z, viewModel.garden.field.supportAt(requireNotNull(viewModel.garden.itemAt(it)), world, it.index))
                            }
                        }
                        layout.warehouseHovered = dragged != null && layout.warehouseIcon.contains(position)
                        layout.flowerBedHovered = dragged != null && layout.flowerBedIcon.contains(position)
                        change.consume()
                    }
                } finally {
                    if (dragged != null && !completed) { viewModel.cancelDrag(); scene?.finishDrag(false) }
                    if (!tapped) viewModel.keepInWarehouse()
                    dragged = null
                    layout.draggedLocation = null
                    layout.warehouseHovered = false
                    layout.flowerBedHovered = false
                }
            }
        }) {
        content(dragged)
        val garden = viewModel.garden
        val draggedItem = dragged?.let(garden::itemAt)
        val decorationBitmap = rememberDecorationBitmap((draggedItem as? GardenDecoration)?.spec)
        Canvas(Modifier.matchParentSize()) {
            val from = dragged ?: return@Canvas
            val item = garden.itemAt(from)
            if (item == null && from != GardenLocation.Signpost) return@Canvas
            val inField = !playing && layout.isField(position)
            val world = if (inField) layout.dragWorld(position, requireNotNull(scene), dragOrigin, dragStart, item) else null
            if (world != null) {
                val footprint = if (item != null) GardenPlacement.footprint(item) else GardenFootprint.Circle(garden.field.signpostRadius)
                val support = item?.let { garden.field.supportAt(it, world, (from as? GardenLocation.Field)?.index ?: -1) } ?: -1
                val points = when (footprint) {
                    is GardenFootprint.Circle -> requireNotNull(scene).footprint(world.x, world.z, footprint.radius, support)
                    is GardenFootprint.Box -> requireNotNull(scene).rectangularFootprint(world.x, world.z, footprint.halfWidth, footprint.halfDepth, support)
                }
                if (points.any { !it.isFinite() }) return@Canvas
                val origin = layout.field.topLeft - layout.origin
                val path = Path().apply {
                    moveTo(origin.x + points[0], origin.y + points[1])
                    for (i in 2 until points.size step 2) lineTo(origin.x + points[i], origin.y + points[i + 1])
                    close()
                }
                val color = if (garden.canPlaceInField(from, world)) Color(0xFF3E8854) else Color(0xFFDA6554)
                drawPath(path, color.copy(alpha = .2f))
                drawPath(path, color, style = Stroke(2.dp.toPx()))
            }
        }
        if (draggedItem is GardenPlant && (dragged !is GardenLocation.Field || playing || !layout.isField(position))) {
            val half = with(LocalDensity.current) { 28.dp.toPx() }
            GardenPlantIcon(draggedItem, Modifier.offset {
                val local = position - layout.origin
                IntOffset((local.x - half).toInt(), (local.y - half).toInt())
            }.size(56.dp))
        }
        if (decorationBitmap != null && draggedItem is GardenDecoration &&
            (dragged !is GardenLocation.Field || playing || !layout.isField(position))) {
            val half = with(LocalDensity.current) { 28.dp.toPx() }
            Image(decorationBitmap, null, Modifier.offset {
                val local = position - layout.origin
                IntOffset((local.x - half).toInt(), (local.y - half).toInt())
            }.size(56.dp))
        }
    }
}
