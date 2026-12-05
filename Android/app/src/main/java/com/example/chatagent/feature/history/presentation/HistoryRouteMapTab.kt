package com.example.chatagent.feature.history.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.clip
import java.util.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.components.HistoryRecordCard
import com.example.chatagent.feature.history.presentation.map.engine.MapLibrePrototypeScreen
import com.example.chatagent.feature.walking.presentation.rememberWalkingMapDerivedData
import com.example.chatagent.feature.history.presentation.map.engine.rememberMapLibrePrototypeController
import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime
import com.example.chatagent.platform.map.route.SelectedHistoryRoute

@Composable
internal fun HistoryRouteMapTab(
    records: List<HistoryItem>,
    bottomNavigationPadding: Dp
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectionScrollRequest by remember { mutableLongStateOf(0L) }
    val routeListState = rememberLazyListState()
    val routeRecords = remember(records) {
        records.mapNotNull { record ->
            val points = record.routePoints.filter {
                it.latitude.isFinite() && it.longitude.isFinite() &&
                    it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0
            }
            record.copy(routePoints = points).takeIf { points.isNotEmpty() }
        }
    }
    val selected = routeRecords.firstOrNull { it.id == selectedId } ?: routeRecords.firstOrNull()
    LaunchedEffect(selected?.id) { selectedId = selected?.id }
    LaunchedEffect(routeRecords.map { it.id }) {
        if (routeRecords.none { it.id == expandedId }) expandedId = null
    }
    LaunchedEffect(selectionScrollRequest) {
        if (selectionScrollRequest == 0L) return@LaunchedEffect
        val index = routeRecords.indexOfFirst { it.id == selected?.id }
        if (index >= 0) routeListState.scrollToItem(index, 0)
    }
    fun selectOrToggle(recordId: String) {
        if (routeRecords.none { it.id == recordId }) return
        if (selected?.id == recordId) {
            expandedId = if (expandedId == recordId) null else recordId
        } else {
            selectedId = recordId
            expandedId = null
        }
        selectionScrollRequest++
    }
    val controller = rememberMapLibrePrototypeController()
    val mapData = rememberWalkingMapDerivedData(
        historyRecords = records,
        selectedCluster = null,
        selectedRecordId = selected?.id,
        themeColor = MaterialTheme.colorScheme.primary
    )
    val routeColor = MaterialTheme.colorScheme.primary.toArgb()
    val routes = remember(selected, routeColor) {
        selected?.let {
            listOf(SelectedHistoryRoute(it.id, it.routePoints, routeColor, it.routeMemos))
        }.orEmpty()
    }

    Column(Modifier.fillMaxSize().padding(bottom = bottomNavigationPadding).padding(top = 16.dp)) {
        if (selected != null) {
            MapLibrePrototypeScreen(
                cells = mapData.historyCells,
                paintedCells = mapData.paintedHistoryCells,
                selectedRoutes = routes,
                historyPoints = emptyList(),
                clusterPoints = emptyList(),
                currentPosition = selected.routePoints.first(),
                hasAccurateLocation = false,
                onHistoryPointClick = ::selectOrToggle,
                onRoutePositionClick = { recordId, _ -> selectOrToggle(recordId) },
                controller = controller,
                bearingDegrees = 0f,
                overviewRoutePoints = selected.routePoints,
                modifier = Modifier.fillMaxWidth().weight(1.2f)
                    .padding(horizontal = 16.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Text(
                "경로 기록 · ${routeRecords.size}개",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
            )
        }
        LazyColumn(
            state = routeListState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (selected == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("표시할 경로 기록이 없습니다.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(routeRecords, key = { it.id }) { record ->
                    val isSelected = record.id == selected.id
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { selectOrToggle(record.id) },
                            shape = MaterialTheme.shapes.medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface,
                            border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(formatClusterDateTime(record.timestamp), style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        record.note.ifBlank { record.locationAddress }.ifBlank { "산책 경로" },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(String.format(Locale.KOREA, "%.2fkm · %d분",
                                        record.walkDistanceMeters / 1000.0, record.walkDurationSeconds / 60),
                                        style = MaterialTheme.typography.labelSmall)
                                    if (isSelected) Text(if (expandedId == record.id) "상세 닫기" else "상세 보기",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                        if (expandedId == record.id) {
                            val originalRecord = records.firstOrNull { it.id == record.id } ?: record
                            HistoryRecordCard(record = originalRecord, onDeleteClick = {}, readOnly = true)
                        }
                    }
                }
            }
        }
    }
}
