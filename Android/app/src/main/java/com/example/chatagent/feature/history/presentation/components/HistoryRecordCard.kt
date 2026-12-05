package com.example.chatagent.feature.history.presentation.components

import com.example.chatagent.designsystem.components.AppCardDefaults

import com.example.chatagent.feature.history.presentation.weatherDisplaySummary


import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.RoundCap
import com.google.maps.android.compose.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import coil.compose.AsyncImage
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.sharing.canShareMovement
import com.example.chatagent.feature.history.domain.coordinates
import com.example.chatagent.feature.history.domain.displaySpeedSegments
import com.example.chatagent.feature.history.domain.representativeTrack
import com.example.chatagent.designsystem.theme.Border
import com.example.chatagent.designsystem.theme.Error
import com.example.chatagent.designsystem.theme.ErrorContainer
import com.example.chatagent.designsystem.theme.Scrim
import com.example.chatagent.designsystem.theme.StatusColors
import com.example.chatagent.designsystem.theme.Surface
import java.io.File
import java.util.*

@Composable
private fun HistoryLocationRow(
    record: HistoryItem,
    isRouteExpanded: Boolean = false,
    onRouteExpandedChange: ((Boolean) -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(16.dp)
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record.locationAddress.ifBlank { "위치 정보 없음" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onRouteExpandedChange != null) {
            Box(
                modifier = Modifier.size(36.dp).clickable(
                    onClickLabel = if (isRouteExpanded) "경로 접기" else "경로 펼치기",
                    role = Role.Button
                ) { onRouteExpandedChange(!isRouteExpanded) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isRouteExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isRouteExpanded) "경로 접기" else "경로 펼치기",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ActivityMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun HistoryRecordCard(
    record: HistoryItem,
    onDeleteClick: () -> Unit = {},
    onPhotoOptionClick: () -> Unit = {},
    onMemoClick: () -> Unit = {},
    onRouteMemoClick: ((RouteMemo) -> Unit)? = null,
    onChatClick: () -> Unit = {},
    readOnly: Boolean = false,
    isRouteMapInteractive: Boolean = false,
    onRouteMapInteractionChange: (Boolean, Rect?) -> Unit = { _, _ -> },
    onRouteMapBoundsChange: (Rect) -> Unit = {},
    onShareClick: (() -> Unit)? = null
) {
    var routeMapBounds by remember(record.id) { mutableStateOf<Rect?>(null) }
    val cardColor = AppCardDefaults.color()
    val innerColor = MaterialTheme.colorScheme.surfaceContainerLow
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardDefaults.Shape,
        color = cardColor,
        border = AppCardDefaults.border(),
        tonalElevation = 0.dp,
        shadowElevation = AppCardDefaults.Elevation
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 카드 상단: 시간, 날씨 뱃지, 삭제 버튼
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = formatRecordTime(record.timestamp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (record.weatherDisplaySummary.isNotBlank()) {
                        Surface(
                            modifier = Modifier.wrapContentWidth(),
                            shape = AppCardDefaults.InsetShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = record.weatherDisplaySummary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                softWrap = true
                            )
                        }
                    }
                }

                if (!readOnly) {
                    // 좌표가 있는 기존 형식의 기록도 친구에게 보낼 수 있다.
                    if (onShareClick != null && record.canShareMovement) {
                        IconButton(onClick = onShareClick) {
                            Icon(Icons.Default.Share, contentDescription = "친구에게 이동 기록 공유")
                        }
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "기록 삭제",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // 위치와 산책 활동 정보를 한 박스에 표시한다.
            run {
                var isRouteExpanded by remember(record.id) { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = innerColor,
                    border = null,
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        HistoryLocationRow(
                            record = record,
                            isRouteExpanded = isRouteExpanded,
                            onRouteExpandedChange = if (record.routePoints.size >= 2) { expanded ->
                                isRouteExpanded = expanded
                                if (!expanded) onRouteMapInteractionChange(false, null)
                            } else null
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val stepCount = record.walkStepCount ?: 0L
                            val minutes = record.walkDurationSeconds / 60
                            val seconds = record.walkDurationSeconds % 60
                            ActivityMetric("걸음 수", String.format(Locale.KOREA, "%,d걸음", stepCount), Modifier.weight(1f))
                            ActivityMetric("거리", String.format(Locale.KOREA, "%.2fkm", record.walkDistanceMeters / 1000.0), Modifier.weight(1f))
                            ActivityMetric("시간", "${minutes}분 ${seconds}초", Modifier.weight(1f))
                        }

                        // 펼쳤을 때 인라인 미니 지도에 Polyline 렌더링
                        if (isRouteExpanded && record.routePoints.size >= 2) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val speedSegments = remember(record) { record.displaySpeedSegments() }
                            val midPoint = record.routePoints[record.routePoints.size / 2]
                            val miniCameraState = rememberCameraPositionState(key = record.id) {
                                position = CameraPosition.fromLatLngZoom(midPoint, 16f)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .onGloballyPositioned { coordinates ->
                                        val bounds = coordinates.boundsInWindow()
                                        routeMapBounds = bounds
                                        if (isRouteMapInteractive) onRouteMapBoundsChange(bounds)
                                    }
                            ) {
                                GoogleMap(
                                    modifier = Modifier.fillMaxSize(),
                                    cameraPositionState = miniCameraState,
                                    uiSettings = MapUiSettings(
                                        zoomControlsEnabled = false,
                                        mapToolbarEnabled = false,
                                        myLocationButtonEnabled = false,
                                        scrollGesturesEnabled = isRouteMapInteractive,
                                        zoomGesturesEnabled = isRouteMapInteractive,
                                        rotationGesturesEnabled = false,
                                        tiltGesturesEnabled = false
                                    )
                                ) {
                                    val themeColor = MaterialTheme.colorScheme.primary
                                    val routeColor = record.accentColorHex?.let { hex ->
                                        try {
                                            val cleanHex = if (hex.startsWith("#")) hex else "#$hex"
                                            Color(android.graphics.Color.parseColor(cleanHex))
                                        } catch (_: Exception) { null }
                                    } ?: themeColor

                                    // 궤적 외곽선
                                    Polyline(
                                        points = record.routePoints,
                                        color = Scrim,
                                        width = 10f,
                                        zIndex = 0f,
                                        jointType = JointType.ROUND,
                                        startCap = RoundCap(),
                                        endCap = RoundCap()
                                    )
                                    // 궤적 본체
                                    Polyline(
                                        points = record.routePoints,
                                        color = routeColor,
                                        width = 6f,
                                        zIndex = 1f,
                                        jointType = JointType.ROUND,
                                        startCap = RoundCap(),
                                        endCap = RoundCap()
                                    )
                                    speedSegments.forEach { part ->
                                        val path = part.coordinates(record.routePoints)
                                        if (path.size >= 2) Polyline(
                                            points = path,
                                            color = when (part.speedRegime) {
                                                "slow" -> Color(0xFF16835D)
                                                "medium", "fast" -> Color(0xFFCE4C45)
                                                else -> routeColor
                                            },
                                            width = 7f,
                                            zIndex = 2f,
                                            jointType = JointType.ROUND,
                                            startCap = RoundCap(),
                                            endCap = RoundCap()
                                        )
                                    }
                                    // 시작점 핀
                                    MarkerComposable(
                                        keys = arrayOf(record.id, "start"),
                                        state = rememberMarkerState(key = "${record.id}_start", position = record.routePoints.first())
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = routeColor,
                                            border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                                            modifier = Modifier.size(20.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                    // 종료점 핀
                                    MarkerComposable(
                                        keys = arrayOf(record.id, "end"),
                                        state = rememberMarkerState(key = "${record.id}_end", position = record.routePoints.last())
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = StatusColors.ErrorLight,
                                            border = androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                                            modifier = Modifier.size(20.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Stop,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                if (!readOnly && !isRouteMapInteractive) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().clickable(
                                            onClickLabel = "지도 이동 활성화",
                                            onClick = { onRouteMapInteractionChange(true, routeMapBounds) }
                                        ),
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                            modifier = Modifier.padding(8.dp)
                                        ) {
                                            Text("지도를 한 번 누르면 이동할 수 있어요",
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                } else if (!readOnly) {
                                    FilledTonalButton(
                                        onClick = { onRouteMapInteractionChange(false, null) },
                                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("지도 이동 종료", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                            if (speedSegments.isEmpty()) {
                                Text("이 기록에는 표시할 속도 구간이 없습니다.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    listOf("걷기" to Color(0xFF16835D),
                                        "비걷기" to Color(0xFFCE4C45)).forEach { (label, color) ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(8.dp).background(color, CircleShape))
                                            Text(label, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (record.playlist.any { it.walkPlayPositions.isNotEmpty() }) {
                var showFlow by remember(record.id) { mutableStateOf(false) }
                TextButton(onClick = { showFlow = !showFlow }) {
                    Text(if (showFlow) "청취 흐름 접기" else "청취 흐름 보기")
                }
                if (showFlow) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val flow by produceState<List<String>?>(null, record.id, record.playlist) {
                        value = com.example.chatagent.feature.history.data.loadWalkTrackFlow(context, record.id, record.playlist)
                    }
                    Text(flow?.joinToString("\n") ?: "곡 분석 불러오는 중…", style = MaterialTheme.typography.bodySmall)
                }
            }

            // 미디어 정보 행 (단일 곡 or 산책 플레이리스트)
            if (record.playlist.size > 1) {
                var isPlaylistExpanded by remember(record.id) { mutableStateOf(false) }
                val representativeTrack = record.playlist.representativeTrack()
                Surface(
                    shape = AppCardDefaults.InsetShape,
                    color = innerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AlbumArtworkOrMusicIcon(
                                artworkUrl = representativeTrack?.artworkUrl.orEmpty(),
                                size = 36.dp
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Playlist",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                        text = "${record.playlist.size}곡",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "${representativeTrack?.title?.ifBlank { "제목 미상" } ?: "제목 미상"} 외 " +
                                        "${record.playlist.filterNot { it === representativeTrack }.sumOf { it.playCount.coerceAtLeast(1) }}회 재생",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconToggleButton(
                                checked = isPlaylistExpanded,
                                onCheckedChange = { isPlaylistExpanded = it },
                            ) {
                                Icon(
                                    imageVector = if (isPlaylistExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isPlaylistExpanded) "노래 목록 접기" else "노래 목록 펼치기"
                                )
                            }
                        }

                        AnimatedVisibility(visible = isPlaylistExpanded) {
                            Column(modifier = Modifier.padding(top = 10.dp)) {
                                HorizontalDivider(color = Border, thickness = 0.8.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                record.playlist.forEachIndexed { index, track ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.width(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = buildString {
                                                    append(track.title.ifBlank { "제목 미상" })
                                                    if (track.playCount > 1) append(" · ${track.playCount}회")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val sub = listOfNotNull(
                                                track.artist.takeIf { it.isNotBlank() },
                                                track.album.takeIf { it.isNotBlank() },
                                                track.genre.takeIf { it.isNotBlank() },
                                                track.appName.takeIf {
                                                    it.isNotBlank() && track.metadataSource != "ITUNES"
                                                }
                                            ).joinToString(" • ")
                                            if (sub.isNotBlank()) {
                                                Text(
                                                    text = sub,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (record.hasRecordedMedia) {
                Surface(
                    shape = AppCardDefaults.InsetShape,
                    color = innerColor,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtworkOrMusicIcon(
                            artworkUrl = record.playlist.firstOrNull()?.artworkUrl.orEmpty(),
                            size = 36.dp
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = record.mediaTitle
                                    .takeUnless { it.isBlank() || it == "재생 중인 미디어 없음" }
                                    ?: "제목 미상",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val track = record.playlist.firstOrNull()
                            val sub = if (track != null) {
                                listOfNotNull(
                                    track.playCount.takeIf { it > 1 }?.let { "${it}회 재생" },
                                    track.artist.takeIf { it.isNotBlank() },
                                    track.album.takeIf { it.isNotBlank() },
                                    track.genre.takeIf { it.isNotBlank() },
                                    track.appName.takeIf {
                                        it.isNotBlank() && track.metadataSource != "ITUNES"
                                    }
                                ).joinToString(" • ")
                            } else {
                                listOfNotNull(
                                    record.mediaArtist.takeIf { it.isNotBlank() },
                                    record.mediaAppName.takeIf { it.isNotBlank() }
                                ).joinToString(" • ")
                            }
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            record.linkedPhotoUris.forEach { uri ->
                AsyncImage(model = uri, contentDescription = "기록에 연결한 사진",
                    modifier = Modifier.fillMaxWidth().height(160.dp),
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            val showPhoto = record.photoPath != null || !readOnly
            val showMemo = record.note.isNotBlank() || !readOnly
            if (showPhoto || showMemo) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showPhoto) {
                        Surface(
                            shape = AppCardDefaults.InsetShape,
                            color = innerColor,
                            border = AppCardDefaults.border(),
                            modifier = Modifier
                                .weight(if (showMemo) 0.42f else 1f)
                                .height(140.dp)
                                .then(if (readOnly) Modifier else Modifier.clickable(onClick = onPhotoOptionClick))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Photo",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    record.accentColorHex?.let { hex ->
                                        val colorVal = hex.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000 or it }
                                        if (colorVal != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(colorVal))
                                            )
                                        }
                                    }
                                }
                                if (record.photoPath != null) {
                                    AsyncImage(
                                        model = File(record.photoPath),
                                        contentDescription = "기록 사진",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AddPhotoAlternate,
                                            contentDescription = "사진 추가",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (showMemo) {
                        Surface(
                            shape = AppCardDefaults.InsetShape,
                            color = innerColor,
                            border = AppCardDefaults.border(),
                            modifier = Modifier
                                .weight(if (showPhoto) 0.58f else 1f)
                                .height(140.dp)
                                .then(if (readOnly) Modifier else Modifier.clickable(onClick = onMemoClick))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Memo",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = record.note.ifBlank { "메모 추가" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 5,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            RouteMemoSummary(record = record, onMemoClick = onRouteMemoClick, containerColor = innerColor)

            if (!readOnly) {
                FilledTonalButton(
                    onClick = onChatClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ChatBubbleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = "이 기록으로 대화하기",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumArtworkOrMusicIcon(
    artworkUrl: String,
    size: androidx.compose.ui.unit.Dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.55f)
        )
        if (artworkUrl.isNotBlank()) {
            AsyncImage(
                // 수정: 내부 파일 경로는 File, HTTP(S) URL은 문자열로 Coil에 전달한다.
                model = if (artworkUrl.startsWith("/")) File(artworkUrl) else artworkUrl,
                contentDescription = "앨범 아트",
                onSuccess = {
                    com.example.chatagent.capability.music.MediaArtworkStore.trace("history_image=display_success")
                },
                onError = {
                    com.example.chatagent.capability.music.MediaArtworkStore.trace("history_image=display_error type=${it.result.throwable.javaClass.simpleName} local=${artworkUrl.startsWith("/")} exists=${if (artworkUrl.startsWith("/")) File(artworkUrl).isFile else null}")
                },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
