package com.example.chatagent.feature.sharing

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.presentation.components.formatRecordDateGroup
import com.example.chatagent.feature.history.presentation.components.formatRecordTime
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.*
import java.util.Locale

/** 친구와 주고받은 기록의 요약을 먼저 읽고, 선택한 경로의 좌표만 내려받는다. */
@Composable
internal fun FriendWalks(api: FriendSharingApi, friend: WalkFriend, onBack: () -> Unit) {
    val actions = rememberSharingActions()
    var walks by remember { mutableStateOf<List<SharedWalk>?>(null) }
    var preview by remember { mutableStateOf<Pair<SharedWalk, List<LatLng>>?>(null) }
    var confirmRemoval by remember { mutableStateOf(false) }
    fun refresh() = actions.run { preview = null; walks = api.walks(friend) }
    LaunchedEffect(api, friend.id) { refresh() }
    Row {
        TextButton(onClick = onBack) { Text("친구 목록") }
        TextButton(onClick = ::refresh, enabled = !actions.busy) { Text("새로고침") }
        TextButton(onClick = { confirmRemoval = true }, enabled = !actions.busy) { Text("친구 연결 해제") }
    }
    if (walks?.isEmpty() == true) Text("아직 주고받은 이동 기록이 없어요.")
    ActionStatus(actions)
    walks.orEmpty().forEach { walk ->
        val sent = walk.ownerId != friend.id
        key(walk.ownerId, walk.id) {
            HorizontalDivider()
            Text(if (sent) "내가 보낸 기록" else "${friend.name}님이 보낸 기록", style = MaterialTheme.typography.labelMedium)
            Text("${formatRecordDateGroup(walk.timestamp)} ${formatRecordTime(walk.timestamp)}")
            Text(String.format(Locale.KOREA, "%.2f km · %d분 %d초", walk.meters / 1000, walk.seconds / 60, walk.seconds % 60))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val expanded = preview?.first == walk
                OutlinedButton(enabled = !actions.busy, onClick = {
                    if (expanded) preview = null else actions.run { preview = walk to api.route(friend, walk) }
                }) { Text(if (expanded) "경로 접기" else "경로 보기") }
                if (sent) TextButton(enabled = !actions.busy, onClick = {
                    actions.run {
                        api.revoke(friend, walk)
                        if (expanded) preview = null
                        walks = walks.orEmpty() - walk
                        actions.message = "기록 공유를 해제했어요."
                    }
                }) { Text("공유 해제") }
            }
            preview?.takeIf { it.first == walk }?.let { SharedRouteMap(it.second) }
        }
    }
    if (confirmRemoval) AlertDialog(
        onDismissRequest = { confirmRemoval = false },
        title = { Text("${friend.name}님과 연결을 해제할까요?") },
        text = { Text("서로 공유한 기록과 실시간 위치에 대한 접근이 종료됩니다.") },
        confirmButton = { TextButton(onClick = {
            confirmRemoval = false
            actions.run { api.remove(friend); onBack() }
        }) { Text("연결 해제") } },
        dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text("취소") } }
    )
}

@Composable
private fun SharedRouteMap(points: List<LatLng>) {
    if (points.isEmpty()) {
        Text("이 기록에는 GPS 경로가 없어요.")
        return
    }
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(points.first(), 16f) }
    val bounds = remember(points) { LatLngBounds.builder().apply { points.forEach(::include) }.build() }
    val routeColor = MaterialTheme.colorScheme.primary
    GoogleMap(modifier = Modifier.fillMaxWidth().height(210.dp), cameraPositionState = camera,
        uiSettings = MapUiSettings(mapToolbarEnabled = false, zoomControlsEnabled = false),
        onMapLoaded = {
            if (bounds.northeast != bounds.southwest) camera.move(CameraUpdateFactory.newLatLngBounds(bounds, 48))
        }) {
        Marker(state = rememberMarkerState(position = points.first()), title = if (points.size == 1) "기록 위치" else "출발")
        if (points.size > 1) {
            Polyline(points = points, color = routeColor, width = 8f)
            Marker(state = rememberMarkerState(position = points.last()), title = "도착")
        }
    }
}
