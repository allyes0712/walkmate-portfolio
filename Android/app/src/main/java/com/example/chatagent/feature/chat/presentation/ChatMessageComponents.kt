package com.example.chatagent.feature.chat.presentation

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.domain.InferenceMetrics
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubble(
    message: ChatMessage,
    isStreaming: Boolean = false,
    onPasteToInput: ((String) -> Unit)? = null,
    showDetails: Boolean = true,
    routeRecord: com.example.chatagent.feature.history.domain.HistoryItem? = null,
    tailTargetInRoot: Offset? = null,
    onCompareRoute: ((String) -> Unit)? = null,
    onSelectPhoto: ((String) -> Unit)? = null,
    onLinkPhoto: ((String) -> Unit)? = null
) {
    val isUser = message.isUser
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember(message.id) { mutableStateOf(false) }
    var bubbleOriginInRoot by remember(message.id) { mutableStateOf<Offset?>(null) }
    val bubbleColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
    val tailHeight = if (tailTargetInRoot != null) 20.dp else 0.dp

    val copyFullMessage = {
        if (message.text.isNotBlank()) {
            clipboardManager.setText(AnnotatedString(message.text))
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            Toast.makeText(context, "메시지가 클립보드에 복사되었습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (isUser) 40.dp else 0.dp, end = if (isUser) 0.dp else 40.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(
            modifier = Modifier.widthIn(max = if (isUser) 290.dp else 320.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .onGloballyPositioned { bubbleOriginInRoot = it.positionInRoot() }
                    .drawBehind {
                        val target = tailTargetInRoot ?: return@drawBehind
                        val origin = bubbleOriginInRoot ?: return@drawBehind
                        val localTarget = target - origin
                        val bottom = size.height - tailHeight.toPx()
                        if (localTarget.y <= bottom) return@drawBehind

                        val inset = minOf(24.dp.toPx(), size.width / 2f)
                        val baseX = localTarget.x.coerceIn(inset, size.width - inset)
                        val direction = localTarget - Offset(baseX, bottom)
                        val length = direction.getDistance()
                        if (length <= 0f) return@drawBehind
                        val tip = Offset(baseX, bottom) + direction *
                            (minOf(tailHeight.toPx(), length) / length)
                        val halfBase = minOf(9.dp.toPx(), size.width / 4f)
                        // Reserve space in the list item so the tail scrolls with its bubble.
                        drawPath(
                            Path().apply {
                                moveTo(baseX - halfBase, bottom - 1.dp.toPx())
                                lineTo(baseX + halfBase, bottom - 1.dp.toPx())
                                lineTo(tip.x, tip.y)
                                close()
                            },
                            bubbleColor
                        )
                    }
                    .padding(bottom = tailHeight)
            ) {
                Surface(
                    modifier = Modifier.combinedClickable(
                        enabled = message.text.isNotBlank() && !isStreaming,
                        onClick = {},
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuExpanded = true
                        }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    color = bubbleColor
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        if (isUser && message.photoUri != null) {
                            coil.compose.AsyncImage(message.photoUri, "첨부한 사진으로 대화하기", Modifier.size(144.dp)
                                .clickable(enabled = onSelectPhoto != null) { onSelectPhoto?.invoke(message.photoUri) })
                            if (onLinkPhoto != null) TextButton(onClick = { onLinkPhoto(message.photoUri) }) { Text("기록에 연결", color = MaterialTheme.colorScheme.onPrimary) }
                        }
                        if (!isUser && message.routeHistoryId != null) {
                            ChatRouteMapPreview(routeRecord, onCompareRoute)
                            Spacer(Modifier.height(8.dp))
                        }
                        if (!isUser && message.text.isEmpty() && isStreaming) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "답변 생각 중...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = if (isStreaming) "${message.text} ▊" else message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isUser) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("전체 복사") },
                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            copyFullMessage()
                        }
                    )
                    if (onPasteToInput != null) {
                        DropdownMenuItem(
                            text = { Text(if (isUser) "입력창에서 수정" else "입력창에 넣기") },
                            leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onPasteToInput(message.text)
                                Toast.makeText(context, "입력창에 넣었습니다.", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("공유") },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            shareText(context, message.text)
                        }
                    )
                }
            }

            if (showDetails) Text(
                text = message.timestamp,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            // AI 답변 성능 지표 (TTFT, 속도, RAM, 발열, 토큰 수)
            if (showDetails && !isUser && message.metrics != null) {
                InferenceMetricsBadge(metrics = message.metrics)
            }
        }

    }
}

private fun shareText(context: android.content.Context, text: String) {
    try {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, "메시지 공유")
        context.startActivity(shareIntent)
    } catch (e: Exception) {
        Toast.makeText(context, "공유할 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InferenceMetricsBadge(
    metrics: InferenceMetrics,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = modifier.padding(top = 6.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (metrics.isStreaming) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "실시간 생성 중...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. TTFT
                MetricChip(
                    label = "TTFT",
                    value = "${metrics.ttftMs}ms"
                )
                // 2. 속도 (tokens/sec)
                MetricChip(
                    label = "속도",
                    value = String.format(Locale.US, "%.1f tok/s", metrics.tokensPerSec)
                )
                // 3. RAM
                MetricChip(
                    label = "RAM",
                    value = "${metrics.ramUsageMb}MB"
                )
                // 4. 발열
                MetricChip(
                    label = "발열",
                    value = String.format(Locale.US, "%.1f°C", metrics.temperatureCelsius)
                )
                // 5. 토큰 수 및 소요 시간
                val secStr = String.format(Locale.US, "%.1fs", metrics.durationMs / 1000f)
                MetricChip(
                    label = "토큰",
                    value = "${metrics.totalTokens}t ($secStr)"
                )
                metrics.e2eDurationMs?.let { e2e ->
                    MetricChip(
                        label = "E2E",
                        value = String.format(Locale.US, "%.1fs", e2e / 1000f)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChip(
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(
            text = "$label ",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
