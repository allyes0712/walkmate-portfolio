package com.example.chatagent.feature.history.presentation.map.components

import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.components.HistorySummaryBottomCard
import com.example.chatagent.feature.history.presentation.map.components.SingleClusterRecordView

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.designsystem.theme.Surface
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 지도에서 마커를 탭했을 때 하단에 간략히 표시되는 History 요약 카드
 * - 플로팅 UI 카드 자체가 손가락을 따라 실시간으로 좌/우/아래로 스와이프됨
 * - 아래로 스와이프: X 버튼과 동일하게 카드 닫기 (onClose)
 * - 왼쪽/오른쪽으로 스와이프: 플로팅 카드 자체가 스와이프 아웃/인되며 다른 History 기록으로 이동
 */
@Composable
fun HistorySummaryBottomCard(
    cluster: HistoryCluster,
    allClusters: List<HistoryCluster>,
    allRecords: List<HistoryItem> = emptyList(),
    activeRecordId: String? = null,
    originAnchorCluster: HistoryCluster = cluster,
    onActiveRecordChange: ((HistoryItem, HistoryCluster) -> Unit)? = null,
    onActiveClusterChange: ((HistoryCluster) -> Unit)? = null,
    onDeleteRequest: (HistoryItem) -> Unit,
    onClose: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { (configuration.screenWidthDp + 80).dp.toPx() }

    val anchorPos = originAnchorCluster.position

    // 이동 가능한 마커(클러스터) 리스트
    // [서쪽 먼곳 ... 서쪽 가장 가까운곳] + [선택한 앵커 마커] + [동쪽 가장 가까운곳 ... 동쪽 먼곳]
    val navigableClusters = remember(allClusters, anchorPos) {
        if (allClusters.isNotEmpty()) {
            val anchorCluster = allClusters.firstOrNull { it.id == originAnchorCluster.id }
                ?: originAnchorCluster
            val otherClusters = allClusters.filter { it.id != anchorCluster.id }

            val westClusters = mutableListOf<HistoryCluster>()
            val eastClusters = mutableListOf<HistoryCluster>()

            for (c in otherClusters) {
                if (c.position.longitude < anchorPos.longitude) {
                    westClusters.add(c)
                } else {
                    eastClusters.add(c)
                }
            }

            // 서쪽 마커: 앵커로부터 거리 오름차순 (가까운 곳이 0번 인덱스)
            val sortedWest = westClusters.sortedWith(
                compareBy {
                    LocationCaptureHelper.computeDistanceMeters(
                        anchorPos.latitude,
                        anchorPos.longitude,
                        it.position.latitude,
                        it.position.longitude
                    )
                }
            )

            // 동쪽 마커: 앵커로부터 거리 오름차순 (가까운 곳이 0번 인덱스)
            val sortedEast = eastClusters.sortedWith(
                compareBy {
                    LocationCaptureHelper.computeDistanceMeters(
                        anchorPos.latitude,
                        anchorPos.longitude,
                        it.position.latitude,
                        it.position.longitude
                    )
                }
            )

            // 서쪽 먼 곳 -> 서쪽 가장 가까운 곳 -> 앵커 마커 -> 동쪽 가장 가까운 곳 -> 동쪽 먼 곳
            sortedWest.reversed() + listOf(anchorCluster) + sortedEast
        } else {
            listOf(cluster)
        }
    }

    // 현재 표시 중인 마커의 인덱스 계산
    val currentIndex = remember(navigableClusters, cluster) {
        val foundIdx = navigableClusters.indexOfFirst { it.id == cluster.id }
        if (foundIdx >= 0) foundIdx else 0
    }
    val currentCluster = navigableClusters.getOrNull(currentIndex) ?: cluster

    // 앵커 기준 현재 마커의 거리 및 방향 계산
    val distFromAnchor = remember(currentCluster, anchorPos) {
        LocationCaptureHelper.computeDistanceMeters(
            anchorPos.latitude,
            anchorPos.longitude,
            currentCluster.position.latitude,
            currentCluster.position.longitude
        )
    }
    val distanceText = when {
        distFromAnchor < 15.0 -> "선택한 위치"
        else -> {
            val dir = if (currentCluster.position.longitude < anchorPos.longitude) "서쪽 " else "동쪽 "
            String.format(Locale.KOREA, "%s%.2fkm 거리", dir, distFromAnchor / 1000.0)
        }
    }

    // 플로팅 UI 카드 자체의 실시간 위치 오프셋 (X축: 좌우 스와이프, Y축: 아래로 닫기 스와이프)
    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    // 스와이프 완료 후 카드 교체 애니메이션 진행 중 여부 (중복 터치 방지)
    var isSwipingOut by remember { mutableStateOf(false) }

    LaunchedEffect(currentCluster.id) {
        if (!isSwipingOut) {
            dragOffsetX.snapTo(0f)
            dragOffsetY.snapTo(0f)
        }
    }

    val swipeDownThresholdPx = with(density) { 60.dp.toPx() }
    val swipeHorizontalThresholdPx = with(density) { 60.dp.toPx() }

    val canGoWest = currentIndex > 0
    val canGoEast = currentIndex < navigableClusters.size - 1

    // 플로팅 카드 자체가 좌/우로 날아가고 새 카드가 반대편에서 들어오는 애니메이션 함수
    fun performCardSwipe(goWest: Boolean) {
        if (isSwipingOut) return
        val targetIndex = if (goWest) currentIndex - 1 else currentIndex + 1
        if (targetIndex !in navigableClusters.indices) return

        isSwipingOut = true
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        coroutineScope.launch {
            val exitTargetX = if (goWest) screenWidthPx else -screenWidthPx
            val enterStartX = if (goWest) -screenWidthPx else screenWidthPx

            // 1. 현재 플로팅 카드가 해당 방향으로 스와이프 아웃
            dragOffsetX.animateTo(
                targetValue = exitTargetX,
                animationSpec = tween(durationMillis = 150)
            )

            // 2. 새 마커로 데이터 갱신 및 지도 카메라 이동
            val nextCluster = navigableClusters[targetIndex]
            onActiveClusterChange?.invoke(nextCluster)
            onActiveRecordChange?.invoke(
                nextCluster.records.firstOrNull() ?: HistoryItem(id = nextCluster.id, timestamp = System.currentTimeMillis()),
                nextCluster
            )

            // 3. 반대편 바깥에서 중앙(0f)으로 부드럽게 슬라이드 인
            dragOffsetX.snapTo(enterStartX)
            dragOffsetY.snapTo(0f)
            dragOffsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            isSwipingOut = false
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        tonalElevation = 6.dp,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(dragOffsetX.value.roundToInt(), dragOffsetY.value.roundToInt()) }
            .graphicsLayer {
                rotationZ = (dragOffsetX.value / 70f).coerceIn(-6f, 6f)
                val absDist = kotlin.math.abs(dragOffsetX.value)
                alpha = (1f - (absDist / (screenWidthPx * 1.5f))).coerceIn(0.5f, 1f)
            }
            .pointerInput(navigableClusters.size, currentIndex, isSwipingOut) {
                if (isSwipingOut) return@pointerInput
                var totalDragX = 0f

                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDragX = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalDragX += dragAmount
                        coroutineScope.launch {
                            dragOffsetX.snapTo(totalDragX)
                        }
                    },
                    onDragEnd = {
                        coroutineScope.launch {
                            if (totalDragX > swipeHorizontalThresholdPx && canGoWest) {
                                // 오른쪽으로 스와이프 -> 서쪽(좌측) 가장 가까운 마커 불러오기
                                performCardSwipe(goWest = true)
                            } else if (totalDragX < -swipeHorizontalThresholdPx && canGoEast) {
                                // 왼쪽으로 스와이프 -> 동쪽(우측) 가장 가까운 마커 불러오기
                                performCardSwipe(goWest = false)
                            } else {
                                dragOffsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                            }
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch {
                            dragOffsetX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // [상단 드래그 핸들 및 헤더 영역 - 아래로 드래그 시 닫기(onClose)]
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(isSwipingOut) {
                        if (isSwipingOut) return@pointerInput
                        var totalDragY = 0f
                        detectVerticalDragGestures(
                            onDragStart = {
                                totalDragY = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (dragAmount > 0 || totalDragY > 0) {
                                    change.consume()
                                    totalDragY += dragAmount
                                    coroutineScope.launch {
                                        if (totalDragY > 0) {
                                            dragOffsetY.snapTo(totalDragY)
                                        } else {
                                            dragOffsetY.snapTo(totalDragY * 0.15f)
                                        }
                                    }
                                }
                            },
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (totalDragY > swipeDownThresholdPx) {
                                        isSwipingOut = true
                                        dragOffsetY.animateTo(700f, tween(durationMillis = 180))
                                        onClose()
                                    } else {
                                        dragOffsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                                    }
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    dragOffsetY.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
                                }
                            }
                        )
                    }
            ) {
                // [스와이프 안내 드래그 핸들 Pill]
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                    )
                }

                // 상단 헤더: 위치/주소 정보 & [ < 이전 | 인덱스 | 다음 > ] 네비게이션 & 닫기 'X' 버튼
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 좌측: 아이콘 및 주소
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column {
                            val addressText = currentCluster.address.ifBlank { "기록된 위치" }
                            Text(
                                text = addressText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (navigableClusters.isNotEmpty()) {
                                    "${currentIndex + 1} / ${navigableClusters.size}번째 포인트 ($distanceText)"
                                } else {
                                    "1개의 포인트"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 우측: 기록 넘김 네비게이터 및 닫기 버튼
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 서쪽(좌측) 기록 버튼 (<)
                        IconButton(
                            onClick = { performCardSwipe(goWest = true) },
                            enabled = canGoWest && !isSwipingOut,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = "서쪽(좌측) 포인트",
                                tint = if (canGoWest) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // 동쪽(우측) 기록 버튼 (>)
                        IconButton(
                            onClick = { performCardSwipe(goWest = false) },
                            enabled = canGoEast && !isSwipingOut,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = "동쪽(우측) 포인트",
                                tint = if (canGoEast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .height(16.dp)
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                .padding(horizontal = 2.dp)
                        )

                        // 닫기 X 버튼
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "닫기",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Keep the header fixed while the full record content scrolls.
            AnimatedContent(
                targetState = currentCluster to activeRecordId,
                transitionSpec = {
                    fadeIn(animationSpec = tween(140)) togetherWith fadeOut(animationSpec = tween(90))
                },
                label = "HistoryClusterContentFade"
            ) { (targetCluster, targetRecordId) ->
                val sortedRecords = remember(targetCluster, targetRecordId) {
                    targetCluster.records
                        .filter { targetRecordId == null || it.id == targetRecordId }
                        .sortedByDescending { it.timestamp }
                }
                val recordScrollState = rememberScrollState()

                LaunchedEffect(targetCluster.id, targetRecordId) {
                    recordScrollState.scrollTo(0)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(recordScrollState)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (sortedRecords.size <= 1) {
                            val singleRecord = sortedRecords.firstOrNull()
                            if (singleRecord != null) {
                                SingleClusterRecordView(
                                    record = singleRecord,
                                    onDeleteRequest = onDeleteRequest
                                )
                            }
                        } else {
                            sortedRecords.forEachIndexed { index, record ->
                                if (index > 0) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        HorizontalDivider(
                                            modifier = Modifier.weight(1f),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        ) {
                                            Text(
                                                text = "#${sortedRecords.size - index}번째 기록",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        HorizontalDivider(
                                            modifier = Modifier.weight(1f),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                    }
                                }
                                SingleClusterRecordView(
                                    record = record,
                                    onDeleteRequest = onDeleteRequest
                                )
                            }
                        }
                    }

                    if (recordScrollState.maxValue > 0 && recordScrollState.value < recordScrollState.maxValue) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                                        )
                                    )
                                )
                        )
                    }
                }
            }
        }
    }
}
