package com.example.chatagent.feature.chat.presentation

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.feature.memory.extraction.MemoryProcessorStatus
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.ai.runtime.EngineStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ChatContextHeader(
    selectedRecord: HistoryItem?,
    recordCount: Int,
    historyEnabled: Boolean,
    status: EngineStatus,
    activeModelName: String?,
    isMemoryProcessing: Boolean,
    memoryProcessorStatus: MemoryProcessorStatus,
    isSavingMemo: Boolean,
    selectionEnabled: Boolean,
    summaryEnabled: Boolean,
    onSelectConversation: () -> Unit,
    onSummarizeConversation: () -> Unit,
    onModelClick: () -> Unit,
    onMemoryInspectorClick: () -> Unit,
    onDeleteConversationsClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val (statusColor, statusText) = if (isMemoryProcessing) {
        MaterialTheme.colorScheme.primary to memoryProcessorLabel(memoryProcessorStatus)
    } else {
        when (status) {
            is EngineStatus.Ready -> MaterialTheme.colorScheme.tertiary to "로컬 AI 준비 (${status.modelName.substringBeforeLast(".gguf")})"
            is EngineStatus.Generating -> com.example.chatagent.designsystem.theme.CurrentLocation to "생각하는 중..."
            is EngineStatus.Loading -> com.example.chatagent.designsystem.theme.Warning to "모델 로딩 중..."
            is EngineStatus.Error -> MaterialTheme.colorScheme.error to "모델 오류"
            is EngineStatus.Unloaded -> com.example.chatagent.designsystem.theme.TextTertiary to
                (activeModelName?.let { "Loaded Model (${it.substringBeforeLast(".gguf")})" } ?: "모델 미선택")
        }
    }
    val title = selectedRecord?.locationAddress?.ifBlank {
        if (selectedRecord.isWalkRecord) "산책 기록" else "히스토리 기록"
    } ?: if (historyEnabled) "전체 히스토리" else "대화할 기록을 선택하세요"
    val detail = selectedRecord?.let { record ->
        SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(record.timestamp)) +
            record.note.takeIf(String::isNotBlank)?.let { " · ${it.replace('\n', ' ').take(45)}" }.orEmpty()
    } ?: if (historyEnabled) "${recordCount}개의 기록을 참고하고 있어요" else "히스토리 연동이 꺼져 있어요"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = AppCardDefaults.Shape,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = AppCardDefaults.border(selected = selectedRecord != null),
            shadowElevation = AppCardDefaults.Elevation,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, "더보기", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("모델 선택") },
                                leadingIcon = { Icon(Icons.Default.SmartToy, contentDescription = null) },
                                onClick = { menuExpanded = false; onModelClick() }
                            )
                            DropdownMenuItem(
                                text = { Text("Memory Inspector") },
                                leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                onClick = { menuExpanded = false; onMemoryInspectorClick() }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("저장된 대화 비우기") },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                                onClick = { menuExpanded = false; onDeleteConversationsClick() }
                            )
                        }
                    }
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSelectConversation,
                        enabled = selectionEnabled,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("대화 선택", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onSummarizeConversation,
                        enabled = summaryEnabled,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isSavingMemo) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(if (isSavingMemo) "요약 중…" else "요약 저장", maxLines = 1)
                    }
                }
            }
        }

    }
}

internal val ChatQuickPrompts = listOf(
    "최근 기록을 요약해줘",
    "최근에 어디에서 산책했어?",
    "산책 기록의 총 거리와 시간을 알려줘",
    "최근 들은 음악을 알려줘"
)

@Composable
internal fun QuickPromptRow(
    prompts: List<String>,
    enabled: Boolean,
    onPromptClick: (String) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(prompts) { prompt ->
            SuggestionChip(
                onClick = { onPromptClick(prompt) },
                enabled = enabled,
                label = { Text(prompt, style = MaterialTheme.typography.bodySmall) },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

@Composable
internal fun ChatInputBar(
    inputText: String,
    isGenerating: Boolean,
    isMemoryProcessing: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    hasPhoto: Boolean = false
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val inputInteraction = remember { MutableInteractionSource() }
    val inputEnabled = !isGenerating && !isMemoryProcessing
    val sendEnabled = (hasPhoto || inputText.isNotBlank()) && !isMemoryProcessing
    val inputStyle = MaterialTheme.typography.bodyLarge
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 4.dp),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = inputText,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    .padding(vertical = 12.dp, horizontal = 0.dp),
                textStyle = inputStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                interactionSource = inputInteraction,
                maxLines = 4,
                enabled = inputEnabled,
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = if (isMemoryProcessing) "메모리를 정리하는 중..."
                                    else if (isGenerating) "답변 생성 중..."
                                    else "메시지를 입력하세요...",
                                style = inputStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )
            IconButton(
                enabled = inputEnabled,
                modifier = Modifier.size(48.dp),
                onClick = {
                    if (inputText.isNotEmpty()) {
                        onInputChange("")
                    } else {
                        val clipText = clipboardManager.getText()?.text
                        if (!clipText.isNullOrBlank()) {
                            onInputChange(clipText)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            Toast.makeText(context, "클립보드 내용이 붙여넣어졌습니다.", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "클립보드가 비어 있습니다.", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary,
                    disabledContentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                )
            ) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (inputText.isNotEmpty()) Icons.Default.Close else Icons.Default.ContentPaste,
                        contentDescription = if (inputText.isNotEmpty()) "내용 지우기" else "클립보드 붙여넣기",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(
                onClick = if (isGenerating) onStop else onSend,
                enabled = isGenerating || sendEnabled,
                modifier = Modifier.size(48.dp)
            ) {
                Box(
                    modifier = Modifier.size(36.dp).background(
                        when {
                            isGenerating -> MaterialTheme.colorScheme.errorContainer
                            sendEnabled -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isGenerating) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (isGenerating) "중지" else "전송",
                        modifier = Modifier.size(20.dp),
                        tint = when {
                            isGenerating -> MaterialTheme.colorScheme.onErrorContainer
                            sendEnabled -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun DeleteConversationsDialog(
    enabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("저장된 대화를 비울까요?") },
        text = {
            Text("저장된 대화 메시지, 대화 목록, context 연결, 대기 중인 메모리 큐를 모두 삭제합니다. 이미 저장된 atomic memory와 episode summary는 유지됩니다.")
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = enabled) {
                Text("비우기", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}

internal fun memoryProcessorLabel(status: MemoryProcessorStatus): String = when (status) {
    MemoryProcessorStatus.Idle -> "메모리 대기"
    is MemoryProcessorStatus.Switching -> "메모리 모델 로딩 중 (${status.modelName.substringBeforeLast(".gguf")})"
    is MemoryProcessorStatus.Processing -> "메모리 정리 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.Classifying -> "Topic 분류 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.Profiling -> "profile_type 재분류 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.ReclassifyingTopics -> "Topic 재분류 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.CleaningProfiles -> "프로필 정리 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.CleaningGraph -> "${status.level} 그래프 정리 중 (${status.completed + 1}/${status.total})"
    is MemoryProcessorStatus.Restoring -> "대화 모델 복원 중 (${status.modelName.substringBeforeLast(".gguf")})"
}
