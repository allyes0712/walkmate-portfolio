package com.example.chatagent.feature.history.presentation.map.components

import com.example.chatagent.feature.history.presentation.weatherDisplaySummary

import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime
import com.example.chatagent.feature.history.presentation.map.components.SingleClusterRecordView

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.components.RouteMemoSummary
import com.example.chatagent.designsystem.theme.Surface
import java.io.File
import java.util.Locale

/**
 * 지도에서 마커를 탭했을 때 하단에 간략히 표시되는 History 요약 카드
 * - 플로팅 UI 카드 자체가 손가락을 따라 실시간으로 좌/우/아래로 스와이프됨
 * - 아래로 스와이프: X 버튼과 동일하게 카드 닫기 (onClose)
 * - 왼쪽/오른쪽으로 스와이프: 플로팅 카드 자체가 스와이프 아웃/인되며 다른 History 기록으로 이동
 */
@Composable
internal fun SingleClusterRecordView(
    record: HistoryItem,
    onDeleteRequest: (HistoryItem) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 일시
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatClusterDateTime(record.timestamp),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            IconButton(
                onClick = { onDeleteRequest(record) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "이 기록 삭제",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // 미디어 정보
        if (record.weatherDisplaySummary.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = record.weatherDisplaySummary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        // 미디어 정보
        if (record.hasRecordedMedia) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (record.isMediaPlaying) Icons.Default.MusicNote else Icons.Default.MusicOff,
                        contentDescription = null,
                        tint = if (record.isMediaPlaying) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = record.mediaTitle
                                .takeUnless { it.isBlank() || it == "재생 중인 미디어 없음" }
                                ?: "제목 미상",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        val sub = listOfNotNull(
                            record.mediaArtist.takeIf { it.isNotBlank() },
                            record.mediaAppName.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 산책 이동 정보 (기록이 있는 경우)
        if (record.isWalkRecord || record.routePoints.isNotEmpty()) {
            val themeColor = MaterialTheme.colorScheme.primary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = themeColor.copy(alpha = 0.10f),
                border = androidx.compose.foundation.BorderStroke(1.dp, themeColor.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.DirectionsWalk,
                        contentDescription = null,
                        tint = themeColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        val dist = String.format(Locale.KOREA, "%.2f", record.walkDistanceMeters / 1000.0)
                        val mins = record.walkDurationSeconds / 60
                        val secs = record.walkDurationSeconds % 60
                        val timeStr = if (mins > 0) "${mins}분 ${secs}초" else "${secs}초"
                        Text(
                            text = "산책 이동 기록 ",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = themeColor
                        )
                        val avgSpeedStr = if (record.walkDurationSeconds > 0) {
                            val avgMps = record.walkDistanceMeters / record.walkDurationSeconds
                            String.format(Locale.KOREA, " • 평균 %.1f m/s", avgMps)
                        } else ""
                        Text(
                            text = "산책 걸음 수 ${record.walkStepCount?.let { String.format(Locale.KOREA, "%,d걸음", it) } ?: "확인 불가"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = themeColor
                        )
                        Text(
                            text = "${dist}km 이동 • $timeStr$avgSpeedStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (record.routePoints.size >= 2) RouteMemoSummary(record)

        if (!record.isWalkRecord && record.routePoints.isEmpty()) {
            Text(
                text = "기록 시점 오늘 걸음 수: ${record.walkStepCount?.let { String.format(Locale.KOREA, "%,d걸음", it) } ?: "확인 불가"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        // 사진 정보 및 수채화 물들이기 상태
        if (record.photoPath != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = File(record.photoPath),
                        contentDescription = "기록 사진",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "첨부된 사진 ",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                record.accentColorHex?.let { hex ->
                                    val colorVal = hex.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000 or it }
                                    if (colorVal != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(colorVal))
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                    }
                                }
                                Text(
                                    text = "포인트 컬러 그림자 적용 ",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        // 메모 (있을 경우)
        if (record.note.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EditNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = record.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
