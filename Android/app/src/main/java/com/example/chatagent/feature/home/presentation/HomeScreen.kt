package com.example.chatagent.feature.home.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.ui.geometry.Offset
import com.example.chatagent.designsystem.components.GardenGreeting
import com.example.chatagent.designsystem.components.rememberGardenGreetingState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatagent.capability.garden.presentation.GardenSceneSurface
import com.example.chatagent.capability.garden.presentation.rememberGardenScene
import com.example.chatagent.designsystem.components.rememberCurrentDateText
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.presentation.components.*
import com.example.chatagent.feature.game.presentation.shop.GardenShopDialog
import com.example.chatagent.feature.walking.application.reconcileTodayColorPhotos
import com.example.chatagent.feature.walking.application.todayColorPhotoResult
import com.example.chatagent.feature.walking.application.wasTodayColorFound
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.walking.domain.DailyColorFind
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

import com.example.chatagent.feature.game.presentation.*

/** Home assembles garden controls; game state and persistence remain owned by the garden ViewModel. */
@Composable
fun HomeScreen(
    bottomNavigationPadding: Dp = 0.dp,
    viewModel: MergeGardenViewModel = viewModel(),
    // 홈과 산책 기록은 앱이 주입한 같은 저장소에서 오늘의 색상 결과를 읽는다.
    historyRepository: HistoryRepository,
    gardenBinding: GardenHomeBinding? = null,
    onStartWalk: () -> Unit = {},
    onPlayGame: () -> Unit = {},
    selectedCharacterId: String = "rabbit",
    onChooseCharacter: (String) -> Boolean = { false },
    dateString: String = rememberCurrentDateText(),
    weatherText: String = "날씨 확인 중",
    onRefreshWeather: () -> Unit = {},
) {
    val darkSky = com.example.chatagent.designsystem.components.rememberGardenDarkSky()
    val garden = viewModel.garden
    val camera = viewModel.camera
    val selectedField = viewModel.selectedField
    val visualState = remember(garden.field) { garden.field.toVisualState() }
    val scene = gardenBinding?.scene ?: rememberGardenScene(
        state = visualState, selectedCharacterId = selectedCharacterId,
        camera = camera.toVisualCamera(), showSignpost = true, selectedIndex = selectedField ?: -1,
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val gameHapticsEnabled = viewModel.gameHapticsEnabled
    val signpostHeight = 160.dp
    val signpostOverlap = 44.dp
    val signpostTypeface = com.example.chatagent.designsystem.theme.rememberAppTypeface()
    val greeting = rememberGardenGreetingState()
    val coroutineScope = rememberCoroutineScope()
    var rabbitHead by remember { mutableStateOf<Offset?>(null) }
    var signpostActions by remember { mutableStateOf<SignpostActionCenters?>(null) }
    val layout = gardenBinding?.layout ?: remember { GardenDragLayout() }
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showReset by rememberSaveable { mutableStateOf(false) }
    var showShop by rememberSaveable { mutableStateOf(false) }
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
    val placingItem = (viewModel.selection as? GardenLocation.Warehouse)?.let { garden.itemAt(it) as? GardenDecoration }
    BackHandler(placingItem != null) { viewModel.keepInWarehouse() }
    if (gardenBinding == null) SideEffect {
        scene.setSignpostScreenLayout(with(density) { bottomNavigationPadding.toPx() },
            with(density) { signpostHeight.toPx() }, with(density) { signpostOverlap.toPx() })
        scene.setSignpostTypeface(signpostTypeface)
    }
    val onCharacterTap: () -> Unit = {
        val color = DailyColorFind.refresh(context)
        coroutineScope.launch {
            try {
                reconcileTodayColorPhotos(color, historyRepository)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("TodayColorFind", "Could not reconcile today's photo", error)
            }
            val records = historyRepository.records.value
            when {
                wasTodayColorFound(color, records) ->
                    greeting.greetWithColorFound(color.name, color.composeColor)
                todayColorPhotoResult(color, records) == false ->
                    greeting.greet(listOf("사진은 저장됐지만 ${color.name} 계열은 아직 감지되지 않았어. 다시 찾아볼까?"))
                else -> greeting.greetWithColorRecommendation(
                    com.example.chatagent.capability.character.domain.CharacterCatalog
                        .resolve(selectedCharacterId).messages.touchGreetings,
                    color.name, color.composeColor
                )
            }
        }
    }
    SideEffect {
        gardenBinding?.onCharacterTap = onCharacterTap
    }
    val homeContent: @Composable BoxScope.(GardenLocation?) -> Unit = { dragged ->
        Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth().testTag("mergeGardenTouch")
                    .onGloballyPositioned { layout.field = it.boundsInRoot() }) {
                    if (gardenBinding == null) GardenSceneSurface(
                        scene = scene,
                        modifier = Modifier.fillMaxSize(),
                        hitTest = scene::isSignpostAtScreen,
                        onPickedEntity = { entity ->
                            when (scene.signpostActionForEntity(entity)) {
                                com.example.chatagent.capability.garden.scene.GardenSignpostAction.WALK -> onStartWalk()
                                com.example.chatagent.capability.garden.scene.GardenSignpostAction.GAME ->
                                    onPlayGame()
                                null -> Unit
                            }
                        },
                        onFrame = {
                            rabbitHead = scene.rabbitHeadScreenPosition?.let { Offset(it[0], it[1]) }
                            signpostActions = scene.signpostActionScreenPositions()?.let {
                                SignpostActionCenters(Offset(it[0], it[1]), Offset(it[2], it[3]))
                            }
                        },
                    )
                    GardenGreeting(greeting, gardenBinding?.characterHead ?: rabbitHead)
                    Column(Modifier.fillMaxWidth()) {
                        GardenHeader(garden, warehouseButton = {
                            GardenWarehouseToggle(garden, dragged, layout, warehouseExpanded, containerAlpha = 0.76f) {
                                warehouseExpanded = !warehouseExpanded
                            }
                        }, warehousePanel = {
                            GardenWarehouse(garden, viewModel.selection, dragged, layout, viewModel::select,
                                expanded = warehouseExpanded, onHarvest = viewModel::harvestWarehouse)
                        }, darkSky = darkSky, dateString = dateString, weatherText = weatherText,
                            onRefreshWeather = onRefreshWeather, onHelp = { showHelp = true },
                            onShop = { showShop = true },
                            modifier = Modifier.testTag("gardenHeader").onGloballyPositioned { layout.header = it.boundsInRoot() })
                    }
                    SignpostActionAnchors(gardenBinding?.signpostCenters ?: signpostActions)
                }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomNavigationPadding)) {
            IconButton(onClick = viewModel::toggleCamera,
                modifier = Modifier.align(Alignment.Start).padding(start = 16.dp, bottom = 16.dp)
                    .size(48.dp).testTag("cameraToggle")
                    .onGloballyPositioned { layout.cameraButton = it.boundsInRoot() }) {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.76f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Cameraswitch,
                        contentDescription = if (camera.homePreset) "위에서 보는 시점으로 전환" else "정면 시점으로 전환",
                        modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                }
            }
            if (dragged == null && (placingItem != null || viewModel.editingField != null)) {
                DisposableEffect(layout) { onDispose { layout.fieldActions = Rect.Zero } }
                Column(Modifier.fillMaxWidth().onGloballyPositioned { layout.fieldActions = it.boundsInRoot() }) {
                    if (placingItem != null) {
                        Surface(Modifier.fillMaxWidth().padding(12.dp).testTag("decorationPlacement"),
                            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                GardenDecorationPreview(placingItem.spec, Modifier.size(48.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    Text(placingItem.spec.name, style = MaterialTheme.typography.titleSmall)
                                    Text(viewModel.placementError ?: if (GardenTabletop.accepts(placingItem)) "땅이나 테이블 위를 눌러 배치하세요" else "원하는 곳을 눌러 배치하세요", style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = viewModel::keepInWarehouse) { Text("창고 보관") }
                            }
                        }
                    }
                    if (viewModel.editingField != null) {
                        Surface(Modifier.fillMaxWidth().padding(8.dp), shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            viewModel.editingField?.let { garden.field.items.getOrNull(it) }?.let { item ->
                                GardenFieldActions(item, viewModel.fieldEditError, viewModel::resizeSelectedField,
                                    viewModel::rotateSelectedField, viewModel::moveSelectedField,
                                    viewModel::returnSelectedFieldToWarehouse, viewModel::harvest, viewModel::dismissFieldActions,
                                    viewModel::sellSelectedField)
                            }
                        }
                    }
                }
            }
        }
    }
    if (gardenBinding != null) {
        Box(Modifier.fillMaxSize().then(dismissWarehouseOutside)) {
            homeContent(gardenBinding.dragged)
        }
    } else {
        GardenDragSurface(viewModel, scene, layout,
            Modifier.fillMaxSize().background(Color.Transparent).then(dismissWarehouseOutside),
            hapticsEnabled = gameHapticsEnabled, onRabbitTap = onCharacterTap, content = homeContent)
    }
    if (showHelp) GardenHelpDialog(onDismiss = { showHelp = false }, onReset = { showHelp = false; showReset = true })
    if (showReset) GardenResetDialog(onDismiss = { showReset = false }, onReset = { viewModel.reset(); showReset = false })
    if (showShop) GardenShopDialog(onDismiss = { showShop = false }, onCraft = { id ->
        viewModel.craft(id)
    },
        hasWarehouseSpace = garden.warehouse.any { it == null }, wood = garden.wood, flowers = garden.flowers, coins = garden.coins, energy = garden.energy,
        onPurchaseResource = viewModel::purchaseResource,
        selectedCharacter = selectedCharacterId, onChooseCharacter = onChooseCharacter)
}

internal data class SignpostActionCenters(val walk: Offset, val game: Offset)

@Composable
private fun SignpostActionAnchors(centers: SignpostActionCenters?) {
    if (centers == null) return
    val density = androidx.compose.ui.platform.LocalDensity.current
    val width = 72.dp
    val height = with(density) { minOf(48.dp.toPx(), abs(centers.game.y - centers.walk.y)).toDp() }
    val halfWidthPx = with(density) { width.toPx() / 2f }
    val halfHeightPx = with(density) { height.toPx() / 2f }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.offset { IntOffset((centers.walk.x - halfWidthPx).roundToInt(),
            (centers.walk.y - halfHeightPx).roundToInt()) }
            .size(width, height).testTag("signpostWalkButton"))
        Box(Modifier.offset { IntOffset((centers.game.x - halfWidthPx).roundToInt(),
            (centers.game.y - halfHeightPx).roundToInt()) }
            .size(width, height).testTag("signpostGameButton"))
    }
}
