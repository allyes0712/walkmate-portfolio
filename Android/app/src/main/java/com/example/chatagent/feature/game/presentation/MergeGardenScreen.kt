package com.example.chatagent.feature.game.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.components.*
import com.example.chatagent.feature.game.presentation.shop.GardenShopDialog

/** Merge board and flower-bed game. Home and the persistent 3D surface have separate owners. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun MergeGardenScreen(
    bottomNavigationPadding: Dp = 0.dp,
    viewModel: MergeGardenViewModel = viewModel(),
    onReturnHome: () -> Unit,
    selectedCharacterId: String = "rabbit",
    onChooseCharacter: (String) -> Boolean = { false },
) {
    val gameHapticsEnabled = viewModel.gameHapticsEnabled
    val haptic = LocalHapticFeedback.current
    var lastGameHapticEvent by remember(viewModel) { mutableIntStateOf(viewModel.gameHapticEvent) }
    val gameHapticEvent = viewModel.gameHapticEvent
    LaunchedEffect(gameHapticEvent) {
        if (gameHapticEvent != lastGameHapticEvent) {
            lastGameHapticEvent = gameHapticEvent
            if (gameHapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val garden = viewModel.garden
    val layout = remember { GardenDragLayout() }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showReset by rememberSaveable { mutableStateOf(false) }
    var showShop by rememberSaveable { mutableStateOf(false) }
    var flowerBedTab by rememberSaveable { mutableStateOf(false) }
    val selectGameTab: (Boolean) -> Unit = { flowerBedTab = it; viewModel.keepInWarehouse() }
    var warehouseExpanded by rememberSaveable { mutableStateOf(false) }
    var warehouseDismissOrigin by remember { mutableStateOf(Offset.Zero) }
    val dismissWarehouseOutside = Modifier.onGloballyPositioned {
        warehouseDismissOrigin = it.boundsInRoot().topLeft
    }.then(if (warehouseExpanded) Modifier.pointerInput(layout) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val point = down.position + warehouseDismissOrigin
            if (layout.warehousePanel.contains(point) || layout.warehouseIcon.contains(point)) return@awaitEachGesture
            val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
            if (up != null && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                warehouseExpanded = false
            }
        }
    } else Modifier)
    BackHandler(onBack = onReturnHome)
    val returnHome = onReturnHome
    val bedLayout = remember { FlowerBedDragLayout() }
    var selectedBed by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedWarehouse by rememberSaveable { mutableStateOf<Int?>(null) }
    val tapWarehouse: (Int) -> Unit = { index ->
        val flower = viewModel.garden.warehouse.getOrNull(index) as? GardenPlant
        if (flower != null && flower.kind != MergeGarden.GRASS) {
            selectedWarehouse = if (selectedWarehouse == index) null else index
            selectedBed = null
        }
    }
    val tapBed: (Int) -> Unit = { index ->
        selectedBed = if (selectedBed == index || viewModel.garden.flowerBed.slots[index] == null) null else index
        selectedWarehouse = null
    }
    val storeSelected: () -> Unit = {
        selectedBed?.let { if (viewModel.storeFlower(it)) selectedBed = null }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer).then(dismissWarehouseOutside)) {
        Column(Modifier.fillMaxSize().padding(bottom = if (flowerBedTab) bottomNavigationPadding else 64.dp + bottomNavigationPadding)) {
            GardenHeader(garden, dateString = "", weatherText = "",
                onRefreshWeather = {}, onHelp = { showHelp = true }, onShop = { showShop = true },
                showDateWeather = false, onBackHome = returnHome,
                gameHapticsEnabled = gameHapticsEnabled,
                onToggleGameHaptics = viewModel::toggleGameHaptics,
                gameSwitchButton = {
                    if (flowerBedTab) GardenMergeButton { selectGameTab(false) }
                    else GardenFlowerBedButton(garden, layout.draggedLocation, layout) { selectGameTab(true) }
                }, warehouseButton = {
                    GardenWarehouseToggle(garden, layout.draggedLocation, layout, warehouseExpanded) {
                        warehouseExpanded = !warehouseExpanded
                    }
                }, modifier = Modifier.testTag("gameHeader"))
            if (flowerBedTab) {
                FlowerBedDragSurface(viewModel, layout, bedLayout,
                    onTap = { if (it.warehouse) tapWarehouse(it.index) else tapBed(it.index) },
                    onClearSelection = {
                        selectedBed = null
                        selectedWarehouse = null
                        viewModel.keepInWarehouse()
                    },
                    onDrop = { source, target, onWarehouse ->
                        when {
                            source.warehouse && target != null && !target.warehouse -> viewModel.plantFlower(source.index, target.index)
                            !source.warehouse && onWarehouse -> viewModel.storeFlower(source.index, target?.takeIf { it.warehouse }?.index)
                            !source.warehouse && target != null && !target.warehouse -> viewModel.moveFlower(source.index, target.index)
                            source.warehouse && target?.warehouse == true -> viewModel.transfer(GardenLocation.Warehouse(source.index), GardenLocation.Warehouse(target.index))
                            else -> false
                        }
                    }, modifier = Modifier.weight(1f), hapticsEnabled = gameHapticsEnabled) { dragged ->
                    val warehouseDrag = dragged?.takeIf { it.warehouse }?.let { GardenLocation.Warehouse(it.index) }
                    Column(Modifier.fillMaxSize()) {
                        GardenWarehouse(garden, selectedWarehouse?.let { GardenLocation.Warehouse(it) }, warehouseDrag,
                            layout, { (it as? GardenLocation.Warehouse)?.let { source -> tapWarehouse(source.index) } }, warehouseExpanded,
                            onHarvest = { index -> viewModel.harvestWarehouse(index); selectedWarehouse = null })
                        FlowerBedScreen(viewModel, bedLayout, selectedBed, dragged, tapBed, storeSelected, Modifier.weight(1f),
                            onHarvest = { selectedBed?.let { if (viewModel.harvestFlower(it)) selectedBed = null } })
                    }
                }
            } else {
                GardenDragSurface(viewModel, null, layout, Modifier.weight(1f), hapticsEnabled = gameHapticsEnabled, isGameBoard = true) { dragged ->
                    Column(Modifier.fillMaxSize()) {
                        GardenWarehouse(garden, viewModel.selection, dragged, layout, viewModel::select,
                            expanded = warehouseExpanded, onHarvest = viewModel::harvestWarehouse)
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.TopCenter) {
                            MergeBoard(garden, viewModel.selection, dragged, layout,
                                Modifier.width(minOf(maxWidth, maxHeight)), tappedIndex = viewModel.tappedBoardIndex,
                                tapEvent = viewModel.boardTapEvent, onTap = viewModel::select)
                        }
                    }
                }
            }
        }
        if (!flowerBedTab && viewModel.selection is GardenLocation.Board &&
            viewModel.selection?.let(garden::itemAt)?.canHarvest == true) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp + bottomNavigationPadding),
                horizontalArrangement = Arrangement.End) {
                TextButton(onClick = viewModel::harvest) { Text("재화 수확") }
            }
        }
    }
    if (showHelp) GardenHelpDialog(onDismiss = { showHelp = false }, onReset = { showHelp = false; showReset = true })
    if (showReset) GardenResetDialog(onDismiss = { showReset = false }, onReset = { viewModel.reset(); showReset = false })
    if (showShop) GardenShopDialog(onDismiss = { showShop = false }, onCraft = { id ->
        viewModel.craft(id).also { crafted -> if (crafted && !flowerBedTab) onReturnHome() }
    },
        hasWarehouseSpace = garden.warehouse.any { it == null }, wood = garden.wood, flowers = garden.flowers, coins = garden.coins, energy = garden.energy,
        onPurchaseResource = viewModel::purchaseResource,
        selectedCharacter = selectedCharacterId, onChooseCharacter = onChooseCharacter)
}
