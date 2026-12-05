package com.example.chatagent.feature.walking.presentation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroup
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroups
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.presentation.map.KakaoWalkingMap
import com.example.chatagent.feature.walking.presentation.map.FriendMapFocus
import com.example.chatagent.feature.sharing.FriendLocation
import com.google.android.gms.maps.model.LatLng

/** 현재 산책 지도에 실시간 경로와 저장된 발자국 메모를 표시한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalkingView(
    walkTracker: WalkTracker,
    historyRepository: HistoryRepository,
    onBack: (() -> Unit)? = null,
    recenterRequestKey: Long = 0L,
    guideRequestKey: Long = 0L,
    onGuideButtonModeChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    friendLocations: List<FriendLocation> = emptyList(),
    friendFocus: FriendMapFocus? = null
) {
    onBack?.let { backAction -> BackHandler(onBack = backAction) }
    WalkingPermissionEffect(walkTracker)

    val walkState by walkTracker.state.collectAsState()
    val context = LocalContext.current
    val historyRecords by historyRepository.records.collectAsState()
    val memoGroups = remember(historyRecords) {
        SavedRouteMemoGroups.group(historyRecords.flatMap { record ->
            record.routeMemos.map { SavedRouteMemo(record.id, it) }
        })
    }
    var selectedMemoGroup by remember { mutableStateOf<SavedRouteMemoGroup?>(null) }
    var highlightedMemoGroup by remember { mutableStateOf<SavedRouteMemoGroup?>(null) }
    var selectedCoordinate by remember { mutableStateOf<LatLng?>(null) }
    var activeGuideSelection by remember { mutableStateOf<Pair<String, LatLng>?>(null) }
    var lastHandledGuideRequestKey by remember { mutableLongStateOf(guideRequestKey) }
    val activeGuide = remember(historyRecords, walkState.currentPosition, activeGuideSelection) {
        val (recordId, destination) = activeGuideSelection ?: return@remember null
        val record = historyRecords.firstOrNull { it.id == recordId } ?: return@remember null
        savedCoordinateRouteGuide(record, destination, walkState.currentPosition)
    }
    val guideButtonStops = activeGuideSelection != null &&
        selectedCoordinate == activeGuideSelection?.second
    LaunchedEffect(guideButtonStops) {
        onGuideButtonModeChange(guideButtonStops)
    }
    LaunchedEffect(guideRequestKey) {
        if (guideRequestKey == lastHandledGuideRequestKey) return@LaunchedEffect
        lastHandledGuideRequestKey = guideRequestKey
        val destination = selectedCoordinate
        when {
            destination == null -> Toast.makeText(context, "지도에서 목적지 좌표를 먼저 선택해 주세요.", Toast.LENGTH_SHORT).show()
            !walkState.hasAccurateLocation -> Toast.makeText(context, "현재 위치를 확인하는 중이에요.", Toast.LENGTH_SHORT).show()
            activeGuideSelection?.second == destination -> {
                activeGuideSelection = null
                Toast.makeText(context, "경로 표시를 종료했어요.", Toast.LENGTH_SHORT).show()
            }
            else -> {
                val guide = chooseSavedCoordinateRouteGuide(
                    historyRecords, walkState.currentPosition, destination
                )
                if (guide == null) {
                    val message = if (activeGuideSelection == null) {
                        "현재 위치와 목적지를 잇는 저장 경로가 없어요."
                    } else {
                        "새 목적지의 저장 경로가 없어 기존 경로를 유지해요."
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                } else {
                    activeGuideSelection = guide.recordId to destination
                }
            }
        }
    }
    KakaoWalkingMap(
        currentPosition = walkState.currentPosition,
        hasAccurateLocation = walkState.hasAccurateLocation,
        routePoints = walkState.routePoints,
        bearingDegrees = walkState.bearingDegrees,
        isMoving = walkState.isTrackingActive && walkState.isMoving && !walkState.isPaused,
        currentSpeedMps = walkState.currentSpeedMps,
        memoGroups = memoGroups,
        highlightedMemoGroup = highlightedMemoGroup,
        onMemoClick = { group ->
            selectedCoordinate = group.position
            highlightedMemoGroup = group
            selectedMemoGroup = group
        },
        selectedCoordinate = selectedCoordinate.takeIf { highlightedMemoGroup == null },
        onCoordinateClick = { coordinate ->
            selectedCoordinate = coordinate
            highlightedMemoGroup = null
            selectedMemoGroup = null
        },
        guidePoints = activeGuide?.points.orEmpty(),
        recenterRequestKey = recenterRequestKey,
        friendLocations = friendLocations,
        friendFocus = friendFocus,
        modifier = modifier.fillMaxSize()
    )
    selectedMemoGroup?.let { group ->
        ModalBottomSheet(
            onDismissRequest = { selectedMemoGroup = null },
        ) {
            Column(
                Modifier.heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
            ) {
                group.entries.map { it.memo.text }.distinct().forEach { memo ->
                    Text(
                        memo,
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
