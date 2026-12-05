package com.example.chatagent.feature.walking.presentation.components

import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.example.chatagent.feature.history.presentation.map.util.formatClusterDateTime
import com.example.chatagent.feature.history.presentation.map.util.formatHistoryDistance
import com.example.chatagent.feature.history.presentation.map.components.HistorySummaryBottomCard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.designsystem.theme.Surface
import java.util.Locale
import kotlin.math.pow

@Composable
internal fun BoxScope.WalkingHistoryOverlay(
    bottomNavigationPadding: androidx.compose.ui.unit.Dp = 0.dp,
    selectedCluster: HistoryCluster?,
    originAnchorCluster: HistoryCluster?,
    historyClusters: List<HistoryCluster>,
    selectedRecordId: String?,
    distanceFromPreviousSelectionMeters: Double?,
    debugZoom: Float,
    onActiveRecordChange: (HistoryItem) -> Unit,
    onDeleteRequest: (HistoryItem) -> Unit,
    onActiveClusterChange: (HistoryCluster) -> Unit,
    onClose: () -> Unit
) {
    AnimatedVisibility(
        visible = selectedCluster != null,
        enter =
            slideInVertically(
                initialOffsetY = {
                    it / 2
                }
            ) + fadeIn(),
        exit =
            slideOutVertically(
                targetOffsetY = {
                    it / 2
                }
            ) + fadeOut(),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(bottom = bottomNavigationPadding)
            .padding(
                horizontal = 16.dp,
                vertical = 16.dp
            )
            .zIndex(5f)
    ) {
        selectedCluster?.let { cluster ->
            HistorySummaryBottomCard(
                cluster = cluster,
                originAnchorCluster =
                    originAnchorCluster
                        ?: cluster,
                allClusters = historyClusters,
                activeRecordId =
                    selectedRecordId,
                onActiveRecordChange = {
                        record,
                        _ ->
                    onActiveRecordChange(record)
                },
                onDeleteRequest =
                    onDeleteRequest,
                onActiveClusterChange =
                    onActiveClusterChange,
                onClose = onClose
            )
        }
    }

    distanceFromPreviousSelectionMeters
        ?.let { distanceMeters ->
            Surface(
                shape =
                    RoundedCornerShape(8.dp),
                color =
                    Color.Black.copy(
                        alpha = 0.68f
                    ),
                contentColor = Color.White,
                modifier = Modifier
                    .align(
                        Alignment.BottomStart
                    )
                    .padding(
                        start = 12.dp,
                        bottom =
                            if (selectedCluster
                                != null
                            ) {
                                150.dp
                            } else {
                                16.dp
                            }
                    )
                    .zIndex(10f)
            ) {
                Text(
                    text =
                        "이전 선택 지점과 ${
                            formatHistoryDistance(
                                distanceMeters
                            )
                        }",
                    fontSize = 12.sp,
                    fontWeight =
                        FontWeight.Bold,
                    modifier =
                        Modifier.padding(
                            horizontal = 8.dp,
                            vertical = 4.dp
                        )
                )
            }
        }

    Surface(
        shape =
            RoundedCornerShape(8.dp),
        color =
            Color.Black.copy(alpha = 0.65f),
        contentColor = Color.White,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(
                end = 12.dp,
                bottom =
                    if (selectedCluster != null) {
                        150.dp
                    } else {
                        16.dp
                    }
            )
            .zIndex(10f)
    ) {
        Text(
            text =
                String.format(
                    Locale.US,
                    "Zoom: %.2f (3D: %.2fx)",
                    debugZoom,
                    2.0.pow((debugZoom - 16.0f).toDouble()) * 0.50
                ),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier =
                Modifier.padding(
                    horizontal = 8.dp,
                    vertical = 4.dp
                )
        )
    }
}

@Composable
internal fun WalkingDeleteHistoryDialog(
    record: HistoryItem?,
    onDismiss: () -> Unit,
    onConfirmDelete: (HistoryItem) -> Unit
) {
    val target = record ?: return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector =
                    Icons.Default.DeleteOutline,
                contentDescription = null,
                tint =
                    MaterialTheme
                        .colorScheme
                        .error
            )
        },
        title = {
            Text("홈 기록 삭제")
        },
        text = {
            Text(
                "${
                    formatClusterDateTime(
                        target.timestamp
                    )
                } 기록을 삭제하시겠습니까? "
                        + "삭제한 기록은 복구할 수 없습니다."
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmDelete(target)
                },
                colors =
                    ButtonDefaults
                        .buttonColors(
                            containerColor =
                                MaterialTheme
                                    .colorScheme
                                    .error
                        )
            ) {
                Text("삭제")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("취소")
            }
        }
    )
}
