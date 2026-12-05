package com.example.chatagent.feature.walking.presentation
import kotlinx.coroutines.launch

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.feature.history.data.stay.HiddenStaySuggestionStore
import com.example.chatagent.feature.history.domain.stay.HiddenStaySuggestion
import com.example.chatagent.feature.history.domain.stay.dismissalKey
import com.example.chatagent.feature.history.domain.stay.isHiddenBy
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.presentation.map.engine.MapLibrePrototypeScreen
import com.example.chatagent.feature.map.presentation.frequentRouteColor
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroup
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroups
import com.example.chatagent.feature.history.domain.stay.StayPlaceMemoTarget
import com.example.chatagent.feature.history.domain.stay.StayPlaceDay
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.feature.history.domain.stay.days
import com.example.chatagent.feature.history.domain.stay.memoTargets
import com.example.chatagent.feature.history.domain.stay.StayPlaceGroups
import com.example.chatagent.feature.history.domain.stay.StayPlaceSuggestion
import com.example.chatagent.feature.history.domain.stay.StayPlaceSuggestions
import com.example.chatagent.feature.history.presentation.map.engine.MapLibreRoadMapView
import com.example.chatagent.feature.history.presentation.map.engine.rememberMapLibrePrototypeController
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.util.computeCameraCenterAboveHistoryCard
import com.example.chatagent.feature.history.presentation.map.util.groupRecordsIntoClusters
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.domain.DailyColorFind
import com.example.chatagent.feature.walking.presentation.components.WalkingDeleteHistoryDialog
import com.example.chatagent.feature.walking.presentation.components.WalkingHeader
import com.example.chatagent.feature.walking.presentation.components.WalkingHistoryOverlay
import com.example.chatagent.feature.walking.presentation.components.WalkingMapControls
import com.example.chatagent.feature.walking.presentation.components.WalkingViewModeToggle
import com.example.chatagent.feature.walking.presentation.map.WalkingActorLayer
import com.example.chatagent.platform.map.engine.MapLibrePrototypeConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WalkingScreen(
    walkTracker: WalkTracker,
    historyRepository: HistoryRepository,
    today: String = "8월 27일 목요일",
    showBackButton: Boolean = true,
    onBack: () -> Unit = {},
    isRouteOnly: Boolean? = null,
    showMapControls: Boolean = true,
    showPhotoControls: Boolean = true,
    bottomNavigationPadding: androidx.compose.ui.unit.Dp = 0.dp,
    customHeader: (@Composable BoxScope.(isRouteOnlyView: Boolean, onToggleView: () -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val hiddenStayStore = remember(context) { HiddenStaySuggestionStore.getInstance(context) }
    val hiddenStaySuggestions by hiddenStayStore.items.collectAsState()
    val hiddenStayScope = rememberCoroutineScope()
    var isSavingHiddenStay by remember { mutableStateOf(false) }
    val edits: com.example.chatagent.feature.history.presentation.HistoryMutationViewModel =
        androidx.lifecycle.viewmodel.compose.viewModel(factory =
            com.example.chatagent.feature.history.presentation.HistoryMutationViewModel.factory(historyRepository))
    var selectedRouteCoordinate by remember { mutableStateOf<RouteMemoEditorTarget?>(null) }
    var focusedCoordinateRouteId by remember { mutableStateOf<String?>(null) }
    var coordinateCardHeightPx by remember { mutableIntStateOf(0) }
    var routeMemoEditor by remember { mutableStateOf<RouteMemoEditorTarget?>(null) }
    var isSavingRouteMemo by remember { mutableStateOf(false) }
    val editError by edits.error.collectAsState()
    LaunchedEffect(editError) {
        editError?.let { isSavingRouteMemo = false; Toast.makeText(context, it, Toast.LENGTH_LONG).show(); edits.consumeError() }
    }

    val displayToday = remember(today) {
        if (today == "8월 27일 목요일") {
            SimpleDateFormat("M월 d일 EEEE", Locale.KOREA).format(Date())
        } else {
            today
        }
    }

    val walkState by walkTracker.state.collectAsState()
    val todayColor by DailyColorFind.color.collectAsState()
    LaunchedEffect(context) { DailyColorFind.refresh(context) }

    // 수정: 권한/lifecycle, 날씨, 사진 로직을 별도 상태 파일로 분리
    WalkingPermissionEffect(walkTracker)

    val weatherState = rememberWalkingWeatherState()

    val photoCaptureState = rememberWalkingPhotoCaptureState(
        checkpoint = walkTracker::checkpointNow,
        currentPosition = walkState.currentPosition
    )

    val historyRecords by historyRepository.records.collectAsState()
    val memoRoutes = remember(historyRecords) {
        historyRecords.filter { it.routeMemos.isNotEmpty() }.map { record ->
            com.example.chatagent.platform.map.route.SelectedHistoryRoute(
                id = record.id,
                points = emptyList(),
                color = 0,
                memos = record.routeMemos
            )
        }
    }
    val savedMemoGroups = remember(memoRoutes) {
        SavedRouteMemoGroups.group(memoRoutes.flatMap { route -> route.memos.map { SavedRouteMemo(route.id, it) } })
    }
    var selectedSavedMemoGroup by remember { mutableStateOf<SavedRouteMemoGroup?>(null) }
    fun editSavedMemos(entries: List<SavedRouteMemo>) {
        val first = entries.first()
        selectedSavedMemoGroup = null
        routeMemoEditor = RouteMemoEditorTarget(first.recordId, first.position,
            memo = first.memo, savedMemoTargets = entries)
    }
    val onSavedMemoClick: (String, String) -> Unit = { recordId, memoId ->
        selectedRouteCoordinate = null
        savedMemoGroups.firstOrNull { group -> group.entries.any { it.recordId == recordId && it.memo.id == memoId } }?.let { group ->
            if (group.entries.map { it.memo.text }.distinct().size == 1) editSavedMemos(group.entries)
            else selectedSavedMemoGroup = group
        }
    }
    val historyClusters = remember(historyRecords) {
        groupRecordsIntoClusters(historyRecords)
    }
    val historySelection = rememberWalkingHistorySelectionState()

    var internalRouteOnlyView by rememberSaveable { mutableStateOf(true) }
    val isRouteOnlyView = isRouteOnly ?: internalRouteOnlyView

    val mapLibreTerritoryController = rememberMapLibrePrototypeController()
    val mapLibreRouteController = rememberMapLibrePrototypeController()
    val activeMapLibreController = if (isRouteOnlyView) {
        mapLibreRouteController
    } else {
        mapLibreTerritoryController
    }
    val memoSheetHeightPx = with(LocalDensity.current) {
        (LocalConfiguration.current.screenHeightDp.dp * 0.5f).roundToPx()
    }
    DisposableEffect(routeMemoEditor?.position, activeMapLibreController, memoSheetHeightPx) {
        val map = activeMapLibreController.map
        val position = routeMemoEditor?.position
        val previousPadding = map?.cameraPosition?.padding?.clone() ?: doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        if (map != null && position != null) {
            val height = activeMapLibreController.mapView?.height ?: 0
            val bottomInset = memoSheetHeightPx.coerceAtMost((height - 1).coerceAtLeast(0))
            map.animateCamera(org.maplibre.android.camera.CameraUpdateFactory.newCameraPosition(
                org.maplibre.android.camera.CameraPosition.Builder(map.cameraPosition)
                    .target(org.maplibre.android.geometry.LatLng(position.latitude, position.longitude))
                    .padding(doubleArrayOf(previousPadding[0], previousPadding[1], previousPadding[2], bottomInset.toDouble()))
                    .build()
            ), 400)
        }
        onDispose {
            if (position != null && map != null) {
                map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newCameraPosition(
                    org.maplibre.android.camera.CameraPosition.Builder(map.cameraPosition).padding(previousPadding).build()
                ))
            }
        }
    }
    val initialMapZoom = if (isRouteOnlyView) {
        MapLibrePrototypeConfig.ROUTE_INITIAL_ZOOM
    } else {
        MapLibrePrototypeConfig.INITIAL_ZOOM
    }
    val activeMapZoom = activeMapLibreController.zoom.takeIf { it > 0f }
        ?: initialMapZoom.toFloat()

    val themeColor = MaterialTheme.colorScheme.primary
    val mapData = rememberWalkingMapDerivedData(
        historyRecords = historyRecords,
        selectedCluster = historySelection.selectedCluster,
        selectedRecordId = historySelection.selectedRecordId,
        themeColor = themeColor
    )
    val territoryRouteSegments = remember(mapData.roadDensitySegments, themeColor) {
        mapData.roadDensitySegments.map { segment ->
            segment.copy(color = frequentRouteColor(segment.tier, themeColor), isSelected = false)
        }
    }
    var selectedMemoDay by remember(routeMemoEditor) { mutableStateOf<StayPlaceDay?>(null) }
    val displayedRoutes = remember(historyRecords, mapData.selectedRoutes, routeMemoEditor, selectedMemoDay, themeColor) {
        val day = selectedMemoDay
        if (routeMemoEditor == null || day == null) mapData.selectedRoutes
        else {
            val recordIds = day.visits.map { it.recordId }.toSet()
            historyRecords.filter { it.id in recordIds && it.routePoints.size >= 2 }.map { record ->
                SelectedHistoryRoute(record.id, record.routePoints, themeColor.toArgb(), record.routeMemos)
            }
        }
    }
    val selectedWalk = historySelection.selectedRecordId?.let { selectedId ->
        historyRecords.firstOrNull { it.id == selectedId && it.routePoints.size >= 2 }
    }
    val coordinateSelectedRoute = remember(selectedRouteCoordinate, focusedCoordinateRouteId, historyRecords, themeColor) {
        focusedCoordinateRouteId?.takeIf { selectedRouteCoordinate != null }?.let { id ->
            historyRecords.firstOrNull { it.id == id && it.routePoints.size >= 2 }?.let { record ->
                SelectedHistoryRoute(record.id, record.routePoints, themeColor.toArgb(), record.routeMemos)
            }
        }
    }
    val bottomNavigationPx = with(LocalDensity.current) { bottomNavigationPadding.roundToPx() }
    LaunchedEffect(coordinateSelectedRoute?.id, coordinateCardHeightPx, bottomNavigationPx) {
        val route = coordinateSelectedRoute ?: return@LaunchedEffect
        mapLibreTerritoryController.fitRouteAboveCard(
            points = route.points,
            cardHeightPx = coordinateCardHeightPx,
            bottomNavigationPx = bottomNavigationPx,
            density = context.resources.displayMetrics.density
        )
    }
    val coordinateHistories = remember(historyRecords, selectedRouteCoordinate) {
        selectedRouteCoordinate?.let { target ->
            val matches = historiesAtRouteCoordinate(historyRecords, target.position)
            val tappedRecord = historyRecords.firstOrNull { it.id == target.recordId }
            if (tappedRecord != null && matches.none { it.id == tappedRecord.id })
                (matches + tappedRecord).sortedByDescending { it.timestamp }
            else matches
        }.orEmpty()
    }
    // Use the same selection as the highlighted map routes, including tree/cluster taps.
    val selectedStayRecords = remember(historyRecords, historySelection.selectedCluster, historySelection.selectedRecordId) {
        resolveSelectedRouteRecords(historyRecords, historySelection.selectedCluster, historySelection.selectedRecordId)
    }
    val selectedStayRecordIds = selectedStayRecords.map { it.id }.toSet()
    // Analyze saved routes once; selecting a route only changes which suggestions are visible.
    val allStaySuggestions by androidx.compose.runtime.produceState(
        initialValue = emptyList<StayPlaceSuggestion>(),
        key1 = historyRecords
    ) {
        value = emptyList()
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            historyRecords.filter { it.routePoints.size >= 2 }
                .flatMap(StayPlaceSuggestions::analyze)
                .sortedByDescending { it.observedSeconds }
        }
    }
    val staySuggestions = remember(allStaySuggestions, hiddenStaySuggestions, historyRecords, historySelection.selectedCluster, selectedStayRecordIds) {
        // Exclude stale results while updated/deleted records are being reanalyzed.
        val currentRecordIds = historyRecords.map { it.id }.toSet()
        val currentSuggestions = allStaySuggestions.filter { it.recordId in currentRecordIds && !it.isHiddenBy(hiddenStaySuggestions) }
        val visiblePoints = if (historySelection.selectedCluster == null) currentSuggestions
            else currentSuggestions.filter { it.recordId in selectedStayRecordIds }
        StayPlaceGroups.group(visiblePoints)
    }
    LaunchedEffect(selectedWalk?.id, isRouteOnlyView, historyRecords) {
        if ((isRouteOnlyView && selectedRouteCoordinate?.recordId != selectedWalk?.id) ||
            (selectedRouteCoordinate != null && historyRecords.none { it.id == selectedRouteCoordinate?.recordId })) {
            selectedRouteCoordinate = null
        }
    }
    var hasInitialCentered by remember { mutableStateOf(false) }
    var isMemoDialogVisible by remember { mutableStateOf(false) }
    var memoDraft by remember { mutableStateOf("") }

    LaunchedEffect(
        walkState.hasAccurateLocation,
        activeMapLibreController
    ) {
        if (walkState.hasAccurateLocation && !hasInitialCentered) {
            hasInitialCentered = true
            activeMapLibreController.moveTo(
                position = walkState.currentPosition,
                durationMs = 900
            )
        }
    }

    fun focusHistoryCluster(cluster: HistoryCluster) {
        val targetZoom = (
            activeMapLibreController.zoom.takeIf { it > 0f } ?: 15.5f
        ).coerceAtLeast(15.5f)

        val cameraCenter = computeCameraCenterAboveHistoryCard(
            markerPosition = cluster.position,
            zoom = targetZoom,
            bearingDegrees = activeMapLibreController.bearing,
            isMapLibre = true,
            cardHeightDp = 340f
        )

        activeMapLibreController.moveTo(
            position = cameraCenter,
            zoom = targetZoom.toDouble(),
            durationMs = 400
        )
    }

    val onMapLibrePointClick: (String) -> Unit = { pointId ->
        selectedRouteCoordinate = null
        val selectedPlant = mapData.routePlantPoints.firstOrNull { point ->
            point.id == pointId
        }
        historySelection.selectMapPoint(
            pointId = pointId,
            clusters = historyClusters,
            // A route-view plant is already visible at the user's tap point.
            // Re-centering here moves that anchor and can push it behind the
            // newly opened record card, which looks like the plant vanished.
            focusCluster = if (isRouteOnlyView) {
                { _ -> Unit }
            } else {
                ::focusHistoryCluster
            },
            groupedRecordIds = selectedPlant?.selectionIds.orEmpty(),
            groupPosition = selectedPlant?.position
        )
    }

    val onTerritoryClick: (String) -> Unit = { historyId ->
        selectedRouteCoordinate = null
        historySelection.selectTerritory(
            historyId = historyId,
            clusters = historyClusters,
            focusCluster = ::focusHistoryCluster
        )
    }

    val onStaySuggestionClick: (String) -> Unit = { id ->
        staySuggestions.firstOrNull { it.id == id }?.let { group ->
            val targets = group.memoTargets()
            val first = targets.first()
            selectedRouteCoordinate = null
            routeMemoEditor = RouteMemoEditorTarget(
                first.recordId, group.position,
                suggestedStaySeconds = group.observedSeconds,
                batchTargets = targets,
                stayDays = group.days(),
                stayPoints = group.members
            )
        }
    }

    val onRouteClick: (String) -> Unit = { historyId ->
        historySelection.selectTerritory(
            historyId = historyId,
            clusters = historyClusters,
            focusCluster = { _ -> Unit }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (isRouteOnlyView) {
            com.example.chatagent.feature.history.presentation.map.engine.MapLibreRoadMapView(
                staySuggestions = staySuggestions,
                onStaySuggestionClick = onStaySuggestionClick,
                cells = mapData.historyCells,
                paintedCells = mapData.paintedHistoryCells,
                roadSegments = mapData.roadDensitySegments,
                realtimeRoutePoints = if (walkState.isTrackingActive) {
                    walkState.routePoints
                } else {
                    emptyList()
                },
                realtimeColor = themeColor.toArgb(),
                historyPoints = emptyList(),
                selectedRoutes = displayedRoutes,
                memoRoutes = memoRoutes,
                clusterPoints = emptyList(),
                selectedPointIds = mapData.selectedPointIds,
                currentPosition = walkState.currentPosition,
                hasAccurateLocation = walkState.hasAccurateLocation,
                bearingDegrees = walkState.bearingDegrees,
                onHistoryPointClick = onMapLibrePointClick,
                onRouteClick = onRouteClick,
                editableRouteId = selectedWalk?.id,
                selectedRouteCoordinate = selectedRouteCoordinate?.position,
                onMapBackgroundClick = { selectedRouteCoordinate = null },
                onRoutePositionClick = { recordId, position ->
                    if (historySelection.selectedRecordId != recordId) {
                        historySelection.selectTerritory(recordId, historyClusters) { _ -> Unit }
                    }
                    selectedRouteCoordinate = RouteMemoEditorTarget(recordId, position)
                },
                onRouteMemoClick = onSavedMemoClick,
                onTerritoryClick = onTerritoryClick,
                controller = mapLibreRouteController,
                showRoads = true,
                showTerritory = true,
                showMarkers = false,
                showClusters = false,
                modifier = Modifier.fillMaxSize().zIndex(1f)
            )
        } else {
            MapLibrePrototypeScreen(
                staySuggestions = staySuggestions,
                onStaySuggestionClick = onStaySuggestionClick,
                cells = mapData.historyCells,
                paintedCells = mapData.paintedHistoryCells,
                historyPoints = emptyList(),
                selectedRoutes = coordinateSelectedRoute?.let(::listOf) ?: displayedRoutes,
                memoRoutes = memoRoutes,
                clusterPoints = emptyList(),
                frequentRouteSegments = if (coordinateSelectedRoute == null) territoryRouteSegments else emptyList(),
                realtimeRoutePoints = if (walkState.isTrackingActive) {
                    walkState.routePoints
                } else {
                    emptyList()
                },
                realtimeColor = themeColor.toArgb(),
                currentPosition = walkState.currentPosition,
                hasAccurateLocation = walkState.hasAccurateLocation,
                bearingDegrees = walkState.bearingDegrees,
                onHistoryPointClick = onMapLibrePointClick,
                editableRouteId = selectedWalk?.id,
                selectedRouteCoordinate = selectedRouteCoordinate?.position,
                onMapBackgroundClick = { selectedRouteCoordinate = null },
                onRoutePositionClick = { recordId, position ->
                    historySelection.clearSelection()
                    focusedCoordinateRouteId = null
                    selectedRouteCoordinate = RouteMemoEditorTarget(recordId, position)
                },
                onRouteMemoClick = onSavedMemoClick,
                onTerritoryClick = onTerritoryClick,
                controller = mapLibreTerritoryController,
                selectedPointIds = mapData.selectedPointIds,
                modifier = Modifier.fillMaxSize().zIndex(0f)
            )
        }

        // 수정: 3D Actor/말풍선 전체를 별도 layer로 이동
        WalkingActorLayer(
            currentPosition = walkState.currentPosition,
            mapViewProvider = { activeMapLibreController.mapView },
            mapCameraProvider = { activeMapLibreController.cameraSnapshot },
            toScreenLocation = { activeMapLibreController.toScreenLocation(it) },
            plantPoints = emptyList(),
            selectedPointIds = emptySet(),
            synchronizeMapCamera = isRouteOnlyView,
            plantScaleMultiplier = 1f,
            onPlantClick = onMapLibrePointClick,
            onRouteTap = activeMapLibreController::handleRouteTap,
            modifier = Modifier.zIndex(2f)
        )

        // Keep every History/Walking chrome element in one plane above both
        // MapLibre and the Filament actor/plant layer. Child z-indices still
        // control ordering between the header, controls, and record card.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(100f)
        ) {
            if (isRouteOnlyView) {
                RouteCoordinateAddButton(
                    selection = selectedRouteCoordinate.takeIf { it?.recordId == selectedWalk?.id },
                    onAdd = { target -> routeMemoEditor = target }
                )
            } else {
                RouteCoordinateHistoryCard(
                    selection = selectedRouteCoordinate,
                    histories = coordinateHistories,
                    bottomPadding = bottomNavigationPadding,
                    onHeightChanged = { coordinateCardHeightPx = it },
                    onRouteSelectionChange = { focusedCoordinateRouteId = it },
                    onDismiss = { selectedRouteCoordinate = null },
                    onAdd = { target ->
                        routeMemoEditor = target.copy(batchTargets = coordinateHistories.map { record ->
                            StayPlaceMemoTarget(record.id, target.position)
                        })
                    }
                )
            }
            if (showMapControls || showPhotoControls) {
                WalkingMapControls(
                    showPhotoActions = showPhotoControls,
                    showNavigationControls = showMapControls,
                    isTrackingActive = walkState.isTrackingActive,
                    activeWalkPhoto = walkState.activePhoto,
                    hasMemo = walkState.memo.isNotBlank(),
                    findColor = todayColor,
                    onCapturePhoto = photoCaptureState::launchCamera,
                    onOpenPhoto = {
                        walkState.activePhoto?.let(photoCaptureState::editActivePhoto)
                    },
                    onAddMemo = {
                        memoDraft = walkState.memo
                        isMemoDialogVisible = true
                    },
                    onRecenter = {
                        walkTracker.startListeningLocation()
                        activeMapLibreController.moveTo(
                            position = walkState.currentPosition,
                            zoom = initialMapZoom,
                            bearing = 0f,
                            durationMs = 400
                        )
                    },
                    onZoomIn = activeMapLibreController::zoomIn,
                    onZoomOut = activeMapLibreController::zoomOut
                )
            }

            // Walking이 자체적으로 뷰 모드를 관리하는 화면에서는 커스텀 헤더 여부와 관계없이
            // 왼쪽 하단 전환 버튼을 노출한다. History처럼 외부에서 모드를 고정하면 숨긴다.
            if (isRouteOnly == null) {
                WalkingViewModeToggle(
                    isRouteOnlyView = isRouteOnlyView,
                    onToggleView = { internalRouteOnlyView = !isRouteOnlyView }
                )
            }

            WalkingHeader(
                displayToday = displayToday,
                showBackButton = showBackButton,
                onBack = onBack,
                isRouteOnlyView = isRouteOnlyView,
                isTrackingActive = walkState.isTrackingActive,
                hasPastWalkRecords = mapData.allPastWalkRecords.isNotEmpty(),
                hasHistoryMapPoints = mapData.historyMapPoints.isNotEmpty(),
                weather = weatherState.weather,
                isWeatherLoading = weatherState.isLoading,
                onRefreshWeather = weatherState::refresh,
                onToggleView = { internalRouteOnlyView = !isRouteOnlyView },
                customHeader = customHeader
            )

            WalkingHistoryOverlay(
                bottomNavigationPadding = bottomNavigationPadding,
                selectedCluster = historySelection.selectedCluster,
                originAnchorCluster = historySelection.originAnchorCluster,
                historyClusters = historyClusters,
                selectedRecordId = historySelection.selectedRecordId,
                distanceFromPreviousSelectionMeters =
                    historySelection.distanceFromPreviousSelectionMeters,
                debugZoom = activeMapZoom,
                onActiveRecordChange = { historySelection.selectedRecordId = it.id },
                onDeleteRequest = { historySelection.recordToDelete = it },
                onActiveClusterChange = {
                    historySelection.selectClusterFromCard(
                        cluster = it,
                        focusCluster = ::focusHistoryCluster
                    )
                },
                onClose = historySelection::clearSelection
            )

            WalkingPhotoColorDialog(
                photoCaptureState = photoCaptureState,
                activeWalkPhoto = walkState.activePhoto,
                walkTracker = walkTracker
            )
        }

    }

    if (isMemoDialogVisible) {
        AlertDialog(
            onDismissRequest = { isMemoDialogVisible = false },
            title = { Text("산책 메모") },
            text = {
                OutlinedTextField(
                    value = memoDraft,
                    onValueChange = { memoDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("오늘 산책에서 남기고 싶은 내용") },
                    minLines = 3,
                    maxLines = 6
                )
            },
            confirmButton = {
                Button(onClick = {
                    walkTracker.setMemo(memoDraft)
                    isMemoDialogVisible = false
                }) { Text("저장") }
            },
            dismissButton = {
                TextButton(onClick = { isMemoDialogVisible = false }) { Text("취소") }
            }
        )
    }

    selectedSavedMemoGroup?.let { group ->
        SavedRouteMemoGroupDialog(
            group = group,
            onDismiss = { selectedSavedMemoGroup = null },
            onEdit = ::editSavedMemos
        )
    }

    routeMemoEditor?.let { target ->
        RouteMemoBottomSheet(
            target = target,
            selectedStayDate = selectedMemoDay?.date,
            onStayDayClick = { day -> selectedMemoDay = if (selectedMemoDay?.date == day.date) null else day },
            isSaving = isSavingRouteMemo || isSavingHiddenStay,
            onHideSuggestion = if (target.stayPoints.isNotEmpty()) {
                { reason ->
                    hiddenStayScope.launch {
                        isSavingHiddenStay = true
                        try {
                            hiddenStayStore.hide(HiddenStaySuggestion(
                                pointKeys = target.stayPoints.map { it.dismissalKey() }.toSet(),
                                recordIds = target.stayPoints.map { it.recordId }.toSet(),
                                position = target.position, reason = reason
                            ))
                            routeMemoEditor = null
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Toast.makeText(context, "제안을 숨기지 못했습니다.", Toast.LENGTH_LONG).show()
                        } finally { isSavingHiddenStay = false }
                    }
                }
            } else null,
            onDismiss = { routeMemoEditor = null },
            onSave = { text ->
                isSavingRouteMemo = true
                val onSaved: () -> Unit = {
                    isSavingRouteMemo = false
                    selectedRouteCoordinate = null
                    routeMemoEditor = null
                }
                if (target.savedMemoTargets.isNotEmpty()) {
                    edits.updateRecords(target.savedMemoTargets.map { it.recordId }.toSet(), onSuccess = onSaved) { latest ->
                        SavedRouteMemoGroups.updateText(latest, target.savedMemoTargets, text)
                    }
                } else if (target.batchTargets.isNotEmpty()) {
                    val memos = target.batchTargets.associate { recipient ->
                        recipient.recordId to com.example.chatagent.feature.history.domain.RouteMemo(
                            latitude = recipient.position.latitude,
                            longitude = recipient.position.longitude, text = text
                        )
                    }
                    edits.updateRecords(memos.keys, onSuccess = onSaved) { latest ->
                        require(latest.routePoints.size >= 2) { "경로를 찾을 수 없습니다." }
                        latest.copy(routeMemos = latest.routeMemos + memos.getValue(latest.id))
                    }
                } else {
                    val memo = target.memo?.copy(text = text) ?: com.example.chatagent.feature.history.domain.RouteMemo(
                        latitude = target.position.latitude, longitude = target.position.longitude, text = text)
                    edits.update(target.recordId, onSuccess = onSaved) { latest ->
                        require(latest.routePoints.size >= 2) { "경로를 찾을 수 없습니다." }
                        if (target.memo == null) latest.copy(routeMemos = latest.routeMemos + memo)
                        else {
                            check(latest.routeMemos.any { it.id == memo.id }) { "메모가 삭제되었습니다." }
                            latest.copy(routeMemos = latest.routeMemos.map { if (it.id == memo.id) memo else it })
                        }
                    }
                }
            },
            onDelete = {
                isSavingRouteMemo = true
                val onDeleted: () -> Unit = {
                    isSavingRouteMemo = false
                    selectedRouteCoordinate = null
                    routeMemoEditor = null
                }
                if (target.savedMemoTargets.isNotEmpty()) {
                    edits.updateRecords(target.savedMemoTargets.map { it.recordId }.toSet(), onSuccess = onDeleted) { latest ->
                        SavedRouteMemoGroups.delete(latest, target.savedMemoTargets)
                    }
                } else {
                    edits.update(target.recordId, onSuccess = onDeleted) { latest ->
                        latest.copy(routeMemos = latest.routeMemos.filterNot { it.id == target.memo?.id })
                    }
                }
            }
        )
    }

    WalkingDeleteHistoryDialog(
        record = historySelection.recordToDelete,
        onDismiss = { historySelection.recordToDelete = null },
        onConfirmDelete = { record ->
            edits.delete(record.id) {
            historySelection.resetAfterDelete()
            Toast.makeText(
                context,
                "기록이 삭제되었습니다.",
                Toast.LENGTH_SHORT
            ).show()
            }
        }
    )
}
