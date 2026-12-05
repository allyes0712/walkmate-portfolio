package com.example.chatagent.feature.chat.presentation

import com.example.chatagent.designsystem.components.AppCardDefaults

import com.example.chatagent.feature.history.presentation.weatherDisplaySummary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.chatagent.feature.history.domain.HistoryItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun CandidateHistoryCards(
    records: List<HistoryItem>,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = "어느 기록을 말씀하신 건가요? (${records.size}개)",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(records, key = { it.id }) { record ->
                Card(
                    onClick = { onSelect(record.id) },
                    enabled = enabled,
                    modifier = Modifier.width(230.dp),
                    shape = AppCardDefaults.Shape,
                    colors = AppCardDefaults.colors(),
                    border = AppCardDefaults.border(),
                    elevation = AppCardDefaults.elevation()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            text = formatTime(record.timestamp),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        if (record.locationAddress.isNotBlank()) {
                            Text(
                                text = record.locationAddress,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val firstTrack = record.playlist.firstOrNull { it.title.isNotBlank() || it.artist.isNotBlank() }
                        val media = listOf(firstTrack?.title ?: record.mediaTitle, firstTrack?.artist ?: record.mediaArtist)
                            .filter { it.isNotBlank() }
                            .joinToString(" - ")
                        if (media.isNotBlank()) Text("음악: $media", style = MaterialTheme.typography.bodySmall)
                        if (record.weatherDisplaySummary.isNotBlank()) Text("날씨: ${record.weatherDisplaySummary}", style = MaterialTheme.typography.bodySmall)
                        if (record.isWalkRecord) Text(
                            "산책: ${String.format(Locale.KOREA, "%.1f", record.walkDistanceMeters / 1000.0)}km / ${record.walkDurationSeconds / 60}분",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(timestamp: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(timestamp))
}

@Composable
internal fun HistoryPickerCard(
    selectedRecord: HistoryItem?,
    recordCount: Int,
    historyEnabled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val title = selectedRecord?.locationAddress?.ifBlank {
        if (selectedRecord.isWalkRecord) "산책 기록" else "히스토리 기록"
    } ?: if (historyEnabled) "전체 히스토리" else "대화할 기록 선택"
    val subtitle = selectedRecord?.let { record ->
        SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(record.timestamp))
    } ?: if (historyEnabled) "${recordCount}개의 기록을 참고하고 있어요" else "목록에서 히스토리를 선택하세요"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(96.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = AppCardDefaults.Shape,
        colors = AppCardDefaults.colors(selected = selectedRecord != null),
        border = AppCardDefaults.border(selected = selectedRecord != null),
        elevation = AppCardDefaults.elevation()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedRecord?.photoPath != null) {
                AsyncImage(
                    model = File(selectedRecord.photoPath),
                    contentDescription = "기록 사진",
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selectedRecord?.isWalkRecord == true) Icons.AutoMirrored.Filled.DirectionsWalk
                        else Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onClick, enabled = enabled) {
                Text("대화 선택")
            }
        }
    }
}

@Composable
internal fun HistorySelectionDialog(
    records: List<HistoryItem>,
    selectedId: String?,
    historyEnabled: Boolean,
    onSelect: (String?) -> Unit,
    onDisable: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onDisable == null) "사진을 연결할 기록 선택" else "대화할 기록 선택") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onDisable != null) item(key = "all_history") {
                    HistorySelectionCard(
                        record = null,
                        recordCount = records.size,
                        selected = historyEnabled && selectedId == null,
                        onClick = { onSelect(null) }
                    )
                }
                items(records, key = { it.id }) { record ->
                    HistorySelectionCard(
                        record = record,
                        recordCount = records.size,
                        selected = selectedId == record.id,
                        onClick = { onSelect(record.id) }
                    )
                }
                if (records.isEmpty()) {
                    item {
                        Text(
                            "저장된 히스토리가 없습니다.",
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = { if (onDisable != null) TextButton(onClick = onDisable) { Text("연동 끄기") } }
    )
}

@Composable
private fun HistorySelectionCard(
    record: HistoryItem?,
    recordCount: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val title = record?.locationAddress?.ifBlank {
        if (record.isWalkRecord) "산책 기록" else "히스토리 기록"
    } ?: "전체 히스토리"
    val subtitle = record?.let {
        buildList {
            add(SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(it.timestamp)))
            if (it.isWalkRecord) add(String.format(Locale.KOREA, "%.1fkm · %d분", it.walkDistanceMeters / 1_000f, it.walkDurationSeconds / 60))
            if (it.note.isNotBlank()) add(it.note.replace('\n', ' ').take(36))
        }.joinToString(" · ")
    } ?: "${recordCount}개의 기록을 함께 참고합니다"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = AppCardDefaults.Shape,
        colors = AppCardDefaults.colors(selected = selected),
        border = AppCardDefaults.border(selected = selected),
        elevation = AppCardDefaults.elevation()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (record?.photoPath != null) {
                AsyncImage(
                    model = File(record.photoPath),
                    contentDescription = "기록 사진",
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (record?.isWalkRecord == true) Icons.AutoMirrored.Filled.DirectionsWalk else Icons.Default.History,
                        contentDescription = null
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

@Composable
internal fun SelectedHistoryContextBar(
    record: HistoryItem,
    isSavingMemo: Boolean,
    enabled: Boolean,
    onSaveMemo: () -> Unit
) {
    val date = remember(record.timestamp) {
        SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(record.timestamp))
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = record.locationAddress.ifBlank {
                        if (record.isWalkRecord) "산책 기록" else "히스토리 기록"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = date,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                )
            }
            FilledTonalButton(
                onClick = onSaveMemo,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                if (isSavingMemo) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(5.dp))
                Text(if (isSavingMemo) "정리 중" else "노트 만들기")
            }
        }
    }
}
