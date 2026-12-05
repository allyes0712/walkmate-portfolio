package com.example.chatagent.feature.history.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.history.domain.HistorySubView
import com.example.chatagent.designsystem.theme.Surface
import com.example.chatagent.designsystem.components.TopViewControls
import com.example.chatagent.designsystem.components.TopControlIconButton
import com.example.chatagent.feature.history.presentation.components.HistorySearchEmptyView
import com.example.chatagent.feature.history.presentation.components.EmptyHistoryView
import com.example.chatagent.feature.history.presentation.components.HistoryDayPreview
import com.example.chatagent.feature.history.presentation.components.HistoryPhotoFeed
import com.example.chatagent.feature.history.presentation.components.HistoryRecordCard
import com.example.chatagent.feature.history.presentation.components.HistorySubViewSelector
import com.example.chatagent.feature.history.presentation.components.HistorySummaryCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryContent(
    modifier: Modifier,
    currentSubView: HistorySubView,
    onSubViewSelected: (HistorySubView) -> Unit,
    bottomNavigationPadding: androidx.compose.ui.unit.Dp,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    records: List<HistoryItem>,
    filteredRecords: List<HistoryItem>,
    groupedRecords: Map<String, List<HistoryItem>>,
    todayRecordsCount: Int,
    mediaConnectedCount: Int,
    onOpenFriends: () -> Unit,
    onShareRecord: (HistoryItem) -> Unit,
    onDeleteRecord: (HistoryItem) -> Unit,
    onPhotoOption: (HistoryItem) -> Unit,
    onEditMemo: (HistoryItem) -> Unit,
    onEditRouteMemo: (HistoryItem, RouteMemo) -> Unit,
    onChatWithHistory: (HistoryItem) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val imeBottomPadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val historyBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    var selectedPhotoDay by remember { mutableStateOf<HistoryDayPreview?>(null) }
    var photoSelectionRequest by remember { mutableLongStateOf(0L) }
    val photoListState = rememberLazyListState()
    var isSearchOpen by remember { mutableStateOf(false) }
    var activeRouteMapId by remember { mutableStateOf<String?>(null) }
    var activeRouteMapBounds by remember { mutableStateOf<Rect?>(null) }
    var contentWindowOrigin by remember { mutableStateOf(Offset.Zero) }
    fun closeRouteMapInteraction() {
        activeRouteMapId = null
        activeRouteMapBounds = null
    }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(currentSubView) {
        closeRouteMapInteraction()
    }
    LaunchedEffect(searchQuery, selectedPhotoDay?.dayStartMillis, records.map { it.id }) {
        closeRouteMapInteraction()
    }
    LaunchedEffect(searchQuery) {
        selectedPhotoDay = null
    }
    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) searchFocusRequester.requestFocus()
    }
    LaunchedEffect(photoSelectionRequest) {
        if (photoSelectionRequest > 0L) photoListState.animateScrollToItem(2)
    }
    BackHandler(enabled = isSearchOpen) {
        focusManager.clearFocus()
        isSearchOpen = false
    }

    Box(modifier = modifier.fillMaxSize()
        .onGloballyPositioned { contentWindowOrigin = it.positionInWindow() }
        .pointerInput(activeRouteMapId, activeRouteMapBounds, contentWindowOrigin) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val bounds = activeRouteMapBounds
                if (activeRouteMapId != null && bounds != null && !bounds.contains(down.position + contentWindowOrigin)) {
                    // The first outside touch only leaves map mode; it must not trigger a card action.
                    down.consume()
                    closeRouteMapInteraction()
                }
            }
        }) {
        Column(modifier = Modifier.fillMaxSize().background(historyBackground)) {
            TopViewControls(
                viewSwitcher = {
                    HistorySubViewSelector(
                        currentSubView = currentSubView,
                        onSubViewSelected = onSubViewSelected
                    )
                },
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TopControlIconButton(Icons.Default.People, "친구와 공유한 기록", onOpenFriends)
                        TopControlIconButton(Icons.Outlined.Search, "History 검색 열기", { isSearchOpen = true })
                    }
                }
            )
            Box(modifier = Modifier.weight(1f)) {
                if (currentSubView == HistorySubView.MAP) {
                    HistoryRouteMapTab(
                        records = filteredRecords,
                        bottomNavigationPadding = bottomNavigationPadding
                    )
                }
                // 리스트와 캘린더 뷰 사이의 전환
                androidx.compose.animation.AnimatedVisibility(
                    visible = currentSubView == HistorySubView.LIST,
                    enter = fadeIn(animationSpec = tween(150)),
                    exit = fadeOut(animationSpec = tween(150)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(10f)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(historyBackground)
                            .padding(horizontal = 16.dp),
                        userScrollEnabled = activeRouteMapId == null,
                        contentPadding = PaddingValues(
                            top = 16.dp,
                            bottom = 32.dp + imeBottomPadding + bottomNavigationPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(key = "history-summary") {
                            HistorySummaryCard(
                                totalRecordsCount = filteredRecords.size,
                                todayRecordsCount = todayRecordsCount,
                                mediaConnectedCount = mediaConnectedCount
                            )
                        }
                        if (filteredRecords.isEmpty()) {
                            // 기록 목록 또는 빈 화면
                            item {
                                if (records.isEmpty()) {
                                    EmptyHistoryView()
                                } else {
                                    HistorySearchEmptyView(
                                        searchQuery = searchQuery
                                    )
                                }
                            }
                        } else {
                            groupedRecords.forEach { (dateHeader, itemsInGroup) ->
                                item {
                                    Text(
                                        text = dateHeader,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                    )
                                }

                                items(itemsInGroup, key = { it.id }) { record ->
                                    HistoryRecordCard(
                                        record = record,
                                        onDeleteClick = { onDeleteRecord(record) },
                                        onPhotoOptionClick = { onPhotoOption(record) },
                                        onMemoClick = { onEditMemo(record) },
                                        onRouteMemoClick = { onEditRouteMemo(record, it) },
                                        onChatClick = { onChatWithHistory(record) },
                                        onShareClick = { onShareRecord(record) },
                                        isRouteMapInteractive = activeRouteMapId == record.id,
                                        onRouteMapInteractionChange = { active, bounds ->
                                            activeRouteMapId = record.id.takeIf { active }
                                            activeRouteMapBounds = bounds.takeIf { active }
                                        },
                                        onRouteMapBoundsChange = { bounds ->
                                            if (activeRouteMapId == record.id) activeRouteMapBounds = bounds
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = currentSubView == HistorySubView.CALENDAR,
                    enter = fadeIn(animationSpec = tween(150)),
                    exit = fadeOut(animationSpec = tween(150)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(10f)
                ) {
                    LazyColumn(
                        state = photoListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(historyBackground)
                            .padding(horizontal = 16.dp),
                        userScrollEnabled = activeRouteMapId == null,
                        contentPadding = PaddingValues(
                            top = 16.dp,
                            bottom = 32.dp + bottomNavigationPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        item(key = "history-summary") {
                            HistorySummaryCard(
                                totalRecordsCount = filteredRecords.size,
                                todayRecordsCount = todayRecordsCount,
                                mediaConnectedCount = mediaConnectedCount
                            )
                        }
                        item(key = "photo-calendar") {
                            HistoryPhotoFeed(
                                records = filteredRecords,
                                onDayClick = { day ->
                                    selectedPhotoDay = day
                                    photoSelectionRequest++
                                },
                                onMonthChanged = { selectedPhotoDay = null },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        selectedPhotoDay?.let { selectedDay ->
                            val dayRecords = selectedDay.records.mapNotNull { selected ->
                                filteredRecords.firstOrNull { it.id == selected.id }
                            }
                            item(key = "selected-day-header-${selectedDay.dayStartMillis}") {
                                Text(
                                    text = "${selectedDay.year}년 ${selectedDay.month}월 ${selectedDay.dayOfMonth}일 · ${dayRecords.size}개 기록",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            items(dayRecords, key = { "photo-record-${it.id}" }) { record ->
                                HistoryRecordCard(
                                    record = record,
                                    onDeleteClick = { onDeleteRecord(record) },
                                    onPhotoOptionClick = { onPhotoOption(record) },
                                    onMemoClick = { onEditMemo(record) },
                                    onRouteMemoClick = { onEditRouteMemo(record, it) },
                                    onChatClick = { onChatWithHistory(record) },
                                    onShareClick = { onShareRecord(record) },
                                    isRouteMapInteractive = activeRouteMapId == record.id,
                                    onRouteMapInteractionChange = { active, bounds ->
                                        activeRouteMapId = record.id.takeIf { active }
                                        activeRouteMapBounds = bounds.takeIf { active }
                                    },
                                    onRouteMapBoundsChange = { bounds ->
                                        if (activeRouteMapId == record.id) activeRouteMapBounds = bounds
                                    }
                                )
                            }
                        }
                    }
                }

            }
        }

        AnimatedVisibility(
            visible = isSearchOpen,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(20f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        focusManager.clearFocus()
                        isSearchOpen = false
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 72.dp)
                        .clickable {}
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocusRequester),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                focusManager.clearFocus()
                                isSearchOpen = false
                            }),
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = if (searchQuery.isNotBlank()) {
                                { IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "검색어 지우기")
                                } }
                            } else null,
                            placeholder = { Text("메모, 장소, 음악, 날짜 검색") },
                            label = { Text("History 검색") }
                        )
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            isSearchOpen = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "검색창 닫기")
                        }
                    }
                }
            }
        }
    }
}
