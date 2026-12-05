package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.designsystem.theme.StatusColors
import com.example.chatagent.feature.walking.domain.DailyFindColor
import com.example.chatagent.feature.walking.domain.WalkState
import java.util.Locale

/** Displays monitoring information; session and Android activity work is provided as callbacks. */
@Composable
internal fun WalkOverlayPanel(
    visible: Boolean,
    walkState: WalkState,
    todayColor: DailyFindColor?,
    isSavingPhoto: Boolean,
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickPhoto: () -> Unit,
    onFinishWalk: () -> Unit,
    onStartWalk: (Boolean) -> Unit,
    onStopSimulation: () -> Unit,
    onOpenMap: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it / 3 }),
        exit = fadeOut(tween(150)) + slideOutVertically(targetOffsetY = { -it / 3 }),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(100f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clickable(enabled = false) {} // 상위 클릭 전파 차단
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WalkOverlayPanelHeader(walkState.isTrackingActive, onDismiss)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    WalkOverlayMetrics(walkState)
                    Text(
                        text = walkState.liveStepCount?.let {
                            "걸음 수 ${String.format(Locale.KOREA, "%,d", it)}걸음 · 휴대폰 센서"
                        } ?: "걸음 센서 사용 불가",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    WalkOverlayMediaSummary(walkState)
                    WalkOverlayControls(
                        walkState = walkState,
                        todayColor = todayColor,
                        isSavingPhoto = isSavingPhoto,
                        onTakePhoto = onTakePhoto,
                        onPickPhoto = onPickPhoto,
                        onFinishWalk = onFinishWalk,
                        onStartWalk = onStartWalk,
                        onStopSimulation = onStopSimulation,
                        onOpenMap = onOpenMap
                    )
                }
            }
        }
    }
}

@Composable
private fun WalkOverlayPanelHeader(isTrackingActive: Boolean, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = if (isTrackingActive) "실시간 산책 모니터링" else "산책 & 활동 모니터링",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isTrackingActive) "경로 및 재생 음악이 실시간 기록 중입니다" else "산책을 시작하면 이동 경로와 음악이 기록됩니다",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        IconButton(
            onClick = { onDismiss() },
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "닫기",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun WalkOverlayMetrics(walkState: WalkState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (walkState.totalDistanceMeters >= 1000f) {
                    String.format(Locale.KOREA, "%.2f km", walkState.totalDistanceMeters / 1000f)
                } else {
                    "${walkState.totalDistanceMeters.toInt()} m"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            val minutes = walkState.durationSeconds / 60
            val seconds = walkState.durationSeconds % 60
            Text(
                text = String.format(Locale.KOREA, "%02d:%02d", minutes, seconds),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = Icons.Default.Speed,
                contentDescription = "속도",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = String.format(Locale.KOREA, "%.1f km/h", walkState.currentSpeedMps * 3.6f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        WalkOverlayLocationBadge(walkState)
    }
}

@Composable
private fun WalkOverlayLocationBadge(walkState: WalkState) {
    val badgeBg = when {
        walkState.isTrackingActive && walkState.isMoving -> StatusColors.SuccessContainer
        walkState.isTrackingActive && !walkState.hasAccurateLocation -> StatusColors.WarningContainer
        walkState.isTrackingActive -> StatusColors.SuccessContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val dotColor = when {
        walkState.isTrackingActive && walkState.isMoving -> StatusColors.Success
        walkState.isTrackingActive && !walkState.hasAccurateLocation -> StatusColors.Warning
        walkState.isTrackingActive -> StatusColors.Success
        else -> MaterialTheme.colorScheme.outline
    }
    val badgeText = when {
        walkState.isTrackingActive && walkState.isMoving -> "걷는 중"
        walkState.isTrackingActive && !walkState.hasAccurateLocation -> "위치 수신 중..."
        walkState.isTrackingActive -> "위치 연동됨"
        else -> "대기 중"
    }
    val textColor = when {
        walkState.isTrackingActive && walkState.isMoving -> StatusColors.SuccessDark
        walkState.isTrackingActive && !walkState.hasAccurateLocation -> StatusColors.WarningDark
        walkState.isTrackingActive -> StatusColors.SuccessDark
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(badgeBg)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

@Composable
private fun WalkOverlayMediaSummary(walkState: WalkState) {
    if (walkState.isTrackingActive) {
        if (walkState.playlist.isNotEmpty()) {
            val currentTrack = walkState.playlist.last()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${currentTrack.title} • ${currentTrack.artist}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "${walkState.playlist.size}곡 · ${walkState.playlist.sumOf { it.playCount.coerceAtLeast(1) }}회 기록됨",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }

    // 산책 중 촬영된 대표 사진 표시 바
    if (walkState.isTrackingActive && walkState.activePhoto != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StatusColors.SuccessContainer)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PhotoCamera,
                contentDescription = null,
                tint = StatusColors.SuccessDark,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "루트 대표 사진 등록됨: ${walkState.activePhoto?.address ?: ""}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
