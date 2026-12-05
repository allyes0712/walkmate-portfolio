package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.theme.StatusColors
import com.example.chatagent.feature.walking.domain.DailyFindColor
import com.example.chatagent.feature.walking.domain.WalkState

@Composable
internal fun WalkOverlayControls(
    walkState: WalkState,
    todayColor: DailyFindColor?,
    isSavingPhoto: Boolean,
    onTakePhoto: () -> Unit,
    onPickPhoto: () -> Unit,
    onFinishWalk: () -> Unit,
    onStartWalk: (Boolean) -> Unit,
    onStopSimulation: () -> Unit,
    onOpenMap: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    if (walkState.isTrackingActive) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. 사진 촬영 버튼
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTakePhoto()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = todayColor?.composeColor ?: if (walkState.activePhoto != null) StatusColors.SuccessDark else StatusColors.WarningAmber
                ),
                enabled = !isSavingPhoto
            ) {
                Icon(
                    imageVector = if (walkState.activePhoto != null) Icons.Default.Check else Icons.Default.PhotoCamera,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = when {
                        isSavingPhoto -> "저장 중..."
                        walkState.activePhoto?.colorFindMatched == true -> "오늘의 색 찾음"
                        walkState.activePhoto?.colorFindMatched == false -> "색 미검출 · 재촬영"
                        walkState.activePhoto != null -> "사진 등록됨"
                        else -> todayColor?.let { "${it.name} 찾기" } ?: "사진 촬영"
                    },
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            // 2. 갤러리 선택 보조 버튼
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPickPhoto()
                },
                modifier = Modifier
                    .size(42.dp)
                    .background(if (walkState.activePhoto != null) StatusColors.SuccessContainer else StatusColors.WarningContainer, RoundedCornerShape(12.dp))
                    .border(1.dp, if (walkState.activePhoto != null) StatusColors.SuccessBorder else StatusColors.WarningBorder, RoundedCornerShape(12.dp)),
                enabled = !isSavingPhoto
            ) {
                Icon(
                    imageVector = Icons.Default.AddPhotoAlternate,
                    contentDescription = "갤러리에서 선택",
                    tint = if (walkState.activePhoto != null) StatusColors.SuccessDark else StatusColors.WarningDark,
                    modifier = Modifier.size(19.dp)
                )
            }

            // 3. 산책 종료 버튼
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onFinishWalk()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "산책 종료",
                    maxLines = 1,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        // 하단 보조: 지도 바로가기 & 시뮬레이션 토글
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = {
                    onOpenMap()
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("지도에서 실시간 경로 보기", style = MaterialTheme.typography.labelMedium)
            }

            if (walkState.isSimulating) {
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onStopSimulation()
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("시뮬레이션 정지", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    } else {
        // 산책 시작 버튼 행 (비활성 상태)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onStartWalk(false)
                },
                modifier = Modifier.weight(1.3f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("산책 시작", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onStartWalk(true)
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("시뮬레이션", style = MaterialTheme.typography.labelMedium)
            }
        }

        FilledTonalButton(
            onClick = {
                onOpenMap()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("지도 열기", style = MaterialTheme.typography.labelMedium)
        }
    }
}
