package com.example.chatagent.feature.chat.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.engine.MapLibreRoadMapView
import com.example.chatagent.feature.history.presentation.map.engine.rememberMapLibrePrototypeController
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.google.android.gms.maps.model.LatLng

@Composable
internal fun ChatRouteMapPreview(record: HistoryItem?, onCompare: ((String) -> Unit)? = null) {
    if (record == null || record.routePoints.size < 2) {
        Text("추천 기록이 삭제되었거나 경로가 없어 지도를 표시할 수 없어요.", style = MaterialTheme.typography.bodySmall)
        return
    }
    var expanded by remember(record.id) { mutableStateOf(false) }
    Text("추천 산책 경로", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(8.dp))
    key(record.id) {
        RouteMap(record, interactive = false, modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)))
    }
    TextButton(onClick = { expanded = true }) { Text("경로 크게 보기") }
    if (record.isWalkRecord && onCompare != null) {
        TextButton(onClick = { onCompare(record.id) }) { Text(stringResource(com.walkmate.R.string.compare_similar_walk)) }
    }
    if (expanded) {
        Dialog(onDismissRequest = { expanded = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(12.dp), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(record.locationAddress.ifBlank { "추천 산책 경로" }, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    RouteMap(record, interactive = true, modifier = Modifier.weight(1f).fillMaxWidth())
                    TextButton(onClick = { expanded = false }, modifier = Modifier.fillMaxWidth()) { Text("닫기") }
                }
            }
        }
    }
}

@Composable
private fun RouteMap(record: HistoryItem, interactive: Boolean, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary.toArgb()
    val routes = remember(record.id, record.routePoints, record.routeMemos, color) { listOf(SelectedHistoryRoute(record.id, record.routePoints, color, record.routeMemos)) }
    ChatRouteMap(routes, record.routePoints, "${record.locationAddress} 추천 경로 지도", interactive, modifier)
}

/** 원본 미리보기와 구간 비교가 같은 지도 및 경로 자동 맞춤을 사용한다. */
@Composable
internal fun ChatRouteMap(
    routes: List<SelectedHistoryRoute>, overview: List<LatLng>, description: String, interactive: Boolean, modifier: Modifier
) {
    val controller = rememberMapLibrePrototypeController()
    MapLibreRoadMapView(
        selectedRoutes = routes,
        overviewRoutePoints = overview,
        currentPosition = overview.first(),
        hasAccurateLocation = false,
        historyPoints = emptyList(), clusterPoints = emptyList(),
        onHistoryPointClick = {}, controller = controller,
        showRoads = false, showTerritory = false, showMarkers = false, showClusters = false,
        showAttribution = true, gesturesEnabled = interactive, roadOnlyStyle = false,
        modifier = modifier.semantics { contentDescription = description }
    )
}
