package com.example.chatagent.feature.walking.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.components.HistoryRecordCard
import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime

@Composable
internal fun BoxScope.RouteCoordinateHistoryCard(
    selection: RouteMemoEditorTarget?,
    histories: List<HistoryItem>,
    bottomPadding: Dp,
    onHeightChanged: (Int) -> Unit,
    onRouteSelectionChange: (String?) -> Unit,
    onDismiss: () -> Unit,
    onAdd: (RouteMemoEditorTarget) -> Unit
) {
    if (selection == null) return
    var expandedRecordId by remember(selection.position) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var dismissDragPx by remember(selection.position) { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    fun finishDismissDrag() {
        if (dismissDragPx >= dismissThresholdPx) onDismiss()
        dismissDragPx = 0f
    }
    val scrollConnection = remember(listState, dismissThresholdPx, onDismiss) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || dismissDragPx <= 0f || available.y >= 0f) return Offset.Zero
                val consumed = available.y.coerceAtLeast(-dismissDragPx)
                dismissDragPx += consumed
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                if (source != NestedScrollSource.UserInput || !atTop || available.y <= 0f) return Offset.Zero
                dismissDragPx += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                finishDismissDrag()
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                finishDismissDrag()
                return Velocity.Zero
            }
        }
    }
    LaunchedEffect(expandedRecordId, histories.map { it.id }) {
        val index = histories.indexOfFirst { it.id == expandedRecordId }
        if (index >= 0) listState.scrollToItem(index)
    }
    Box(
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = bottomPadding + 16.dp)
            .onSizeChanged { onHeightChanged(it.height) }
            .nestedScroll(scrollConnection)
            .graphicsLayer { translationY = dismissDragPx }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().pointerInput(selection.position) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                if (dragAmount > 0f || dismissDragPx > 0f) {
                                    dismissDragPx = (dismissDragPx + dragAmount).coerceAtLeast(0f)
                                    change.consume()
                                }
                            },
                            onDragEnd = ::finishDismissDrag,
                            onDragCancel = { dismissDragPx = 0f }
                        )
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(Modifier.size(width = 32.dp, height = 4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            MaterialTheme.shapes.small))
                    Text("이 지점을 지난 History · ${histories.size}개",
                        modifier = Modifier.fillMaxWidth().padding(end = 56.dp),
                        style = MaterialTheme.typography.titleSmall)
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                ) {
                    itemsIndexed(histories, key = { _, record -> record.id }) { index, record ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val expanded = expandedRecordId == record.id
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val nextId = if (expanded) null else record.id
                                    expandedRecordId = nextId
                                    onRouteSelectionChange(nextId)
                                }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(formatClusterDateTime(record.timestamp),
                                        style = MaterialTheme.typography.labelMedium)
                                    Text(record.note.ifBlank { "산책 경로" },
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                }
                                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (expanded) "History 닫기" else "History 열기")
                            }
                            if (expanded) {
                                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                    HistoryRecordCard(record = record, readOnly = true)
                                }
                            }
                        }
                    }
                }
            }
        }
        SmallFloatingActionButton(
            onClick = { onAdd(selection) },
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp).size(48.dp),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Icon(Icons.Default.Add, contentDescription = "이 지점을 지난 전체 History에 발자국 메모 추가")
        }
    }
}
