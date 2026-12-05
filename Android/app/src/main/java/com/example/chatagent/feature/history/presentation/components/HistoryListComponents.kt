package com.example.chatagent.feature.history.presentation.components


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.google.maps.android.compose.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.designsystem.theme.Surface
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun SummaryStatItem(
    icon: ImageVector,
    label: String,
    value: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun HistorySummaryCard(
    totalRecordsCount: Int,
    todayRecordsCount: Int,
    mediaConnectedCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        tonalElevation = 0.dp,
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            SummaryStatItem(
                icon = Icons.Default.BookmarkBorder,
                label = "총 기록 수",
                value = "${totalRecordsCount}개"
            )
            SummaryStatItem(
                icon = Icons.Default.Today,
                label = "오늘 기록",
                value = "${todayRecordsCount}개"
            )
            SummaryStatItem(
                icon = Icons.Default.MusicNote,
                label = "미디어 캡처",
                value = "${mediaConnectedCount}회"
            )
        }
    }
}

@Composable
fun EmptyHistoryView() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.HistoryEdu,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "저장된 기록이 없습니다",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "산책을 마치면 기록을 여기에서 확인할 수 있어요.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )


        }
    }
}

@Composable
internal fun SearchEmptyHistoryView(query: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.SearchOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(42.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text("검색 결과가 없습니다", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = "‘$query’와 일치하는 History가 없습니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

// 날짜 포맷팅 헬퍼
internal fun formatRecordDateGroup(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy년 M월 d일 (E)", Locale.KOREA)
    return sdf.format(Date(timestamp))
}

private fun relativeRecordDateLabel(timestamp: Long): String {
    val now = Calendar.getInstance()
    val recordCal = Calendar.getInstance().apply { timeInMillis = timestamp }

    val isSameDay = now.get(Calendar.YEAR) == recordCal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == recordCal.get(Calendar.DAY_OF_YEAR)
    if (isSameDay) return "오늘"

    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = yesterday.get(Calendar.YEAR) == recordCal.get(Calendar.YEAR) &&
            yesterday.get(Calendar.DAY_OF_YEAR) == recordCal.get(Calendar.DAY_OF_YEAR)
    if (isYesterday) return "어제"

    return ""
}

internal fun formatRecordTime(timestamp: Long): String {
    val sdf = SimpleDateFormat("a h:mm", Locale.KOREA)
    return sdf.format(Date(timestamp))
}

internal fun formatFullDateTime(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy.MM.dd a h:mm", Locale.KOREA)
    return sdf.format(Date(timestamp))
}

internal fun historyMatchesKeyword(record: HistoryItem, keyword: String): Boolean {
    val normalized = keyword.trim().lowercase(Locale.KOREA)
    if (normalized.isBlank()) return true
    val searchable = listOf(
        record.searchableNote,
        record.locationAddress,
        record.mediaTitle,
        record.mediaArtist,
        record.mediaAppName,
        record.id,
        record.accentColorHex.orEmpty(),
        record.weather.orEmpty(),
        record.temperatureFormatted,
        record.humidityFormatted,
        formatFullDateTime(record.timestamp),
        formatRecordDateGroup(record.timestamp),
        relativeRecordDateLabel(record.timestamp)
    ).joinToString(" ").lowercase(Locale.KOREA)
    return searchable.contains(normalized)
}
