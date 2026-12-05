package com.example.chatagent.feature.history.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.chatagent.feature.history.domain.HistoryItem
import java.io.File
import java.util.Calendar

internal data class HistoryDayPreview(
    val dayStartMillis: Long,
    val year: Int,
    val month: Int,
    val dayOfMonth: Int,
    val records: List<HistoryItem>,
    val imageSource: String?
) {
    val showPawPlaceholder: Boolean
        get() = records.isNotEmpty() && imageSource == null
}

@Composable
internal fun HistoryPhotoFeed(
    records: List<HistoryItem>,
    onDayClick: (HistoryDayPreview) -> Unit,
    onMonthChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currentMonth = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            clearTimeOfDay()
        }
    }
    val earliestMonth = remember(records) {
        Calendar.getInstance().apply {
            timeInMillis = records.minOfOrNull { it.timestamp } ?: currentMonth.timeInMillis
            set(Calendar.DAY_OF_MONTH, 1)
            clearTimeOfDay()
        }
    }
    var visibleMonthMillis by rememberSaveable { mutableStateOf(currentMonth.timeInMillis) }
    val visibleMonth = remember(visibleMonthMillis) {
        Calendar.getInstance().apply { timeInMillis = visibleMonthMillis }
    }
    val days = remember(records, visibleMonthMillis) {
        buildMonthHistoryDayPreviews(
            records = records,
            year = visibleMonth.get(Calendar.YEAR),
            month = visibleMonth.get(Calendar.MONTH) + 1
        )
    }
    val canGoPrevious = visibleMonthMillis > earliestMonth.timeInMillis
    val canGoNext = visibleMonthMillis < currentMonth.timeInMillis
    val leadingEmptyDays = visibleMonth.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    val calendarCells = List(leadingEmptyDays) { null } + days

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                enabled = canGoPrevious,
                onClick = {
                    visibleMonth.add(Calendar.MONTH, -1)
                    visibleMonthMillis = visibleMonth.timeInMillis
                    onMonthChanged()
                }
            ) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "이전 달")
            }
            Text(
                text = "${visibleMonth.get(Calendar.YEAR)}년 ${visibleMonth.get(Calendar.MONTH) + 1}월",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                enabled = canGoNext,
                onClick = {
                    visibleMonth.add(Calendar.MONTH, 1)
                    visibleMonthMillis = visibleMonth.timeInMillis
                    onMonthChanged()
                }
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = "다음 달")
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("일", "월", "화", "수", "목", "금", "토").forEach { weekday ->
                Text(
                    text = weekday,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(bottom = 4.dp)
                )
            }
        }

        calendarCells.chunked(7).forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(7) { index ->
                    val day = week.getOrNull(index)
                    Box(modifier = Modifier.weight(1f)) {
                        if (day == null) {
                            Box(Modifier.aspectRatio(1f))
                        } else {
                            HistoryPhotoDayCell(
                                day = day,
                                dateLabel = "${day.year}년 ${day.month}월 ${day.dayOfMonth}일",
                                onClick = { onDayClick(day) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryPhotoDayCell(
    day: HistoryDayPreview,
    dateLabel: String,
    onClick: () -> Unit
) {
    val hasImage = day.imageSource != null
    val hasRecords = day.records.isNotEmpty()
    val labelColor = if (hasImage || hasRecords) Color.White
        else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (day.showPawPlaceholder) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                }
            )
            .clickable(
                enabled = hasRecords,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (day.records.isEmpty()) {
                    "$dateLabel, 기록 없음"
                } else {
                    "$dateLabel, 기록 ${day.records.size}개"
                }
            }
    ) {
        day.imageSource?.let { source ->
            AsyncImage(
                model = source.toImageModel(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
            )
        }

        if (day.showPawPlaceholder) {
            Icon(
                imageVector = Icons.Default.Pets,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(22.dp)
            )
        }

        Text(
            text = day.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = labelColor,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
        )
    }
}

internal fun buildMonthHistoryDayPreviews(
    records: List<HistoryItem>,
    year: Int,
    month: Int
): List<HistoryDayPreview> {
    val recordsByDay = records.groupBy { startOfDay(it.timestamp) }
    val cursor = Calendar.getInstance().apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, 1)
        clearTimeOfDay()
    }
    val dayCount = cursor.getActualMaximum(Calendar.DAY_OF_MONTH)
    return (1..dayCount).map { dayOfMonth ->
        cursor.set(Calendar.DAY_OF_MONTH, dayOfMonth)
        val dayStart = cursor.timeInMillis
        val dayRecords = recordsByDay[dayStart].orEmpty().sortedByDescending { it.timestamp }
        HistoryDayPreview(
            dayStartMillis = dayStart,
            year = year,
            month = month,
            dayOfMonth = dayOfMonth,
            records = dayRecords,
            imageSource = representativeImage(dayRecords)
        )
    }
}

internal fun buildHistoryDayPreviews(
    records: List<HistoryItem>,
    nowMillis: Long = System.currentTimeMillis()
): List<HistoryDayPreview> {
    val recordsByDay = records.groupBy { startOfDay(it.timestamp) }
    val today = startOfDay(nowMillis)
    val earliest = recordsByDay.keys.minOrNull()?.coerceAtMost(today) ?: today
    val cursor = Calendar.getInstance().apply {
        timeInMillis = earliest
        set(Calendar.DAY_OF_MONTH, 1)
    }
    val lastDay = Calendar.getInstance().apply {
        timeInMillis = today
        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
    }.timeInMillis
    val result = mutableListOf<HistoryDayPreview>()

    while (cursor.timeInMillis <= lastDay) {
        val dayStart = cursor.timeInMillis
        val dayRecords = recordsByDay[dayStart].orEmpty().sortedByDescending { it.timestamp }
        result += HistoryDayPreview(
            dayStartMillis = dayStart,
            year = cursor.get(Calendar.YEAR),
            month = cursor.get(Calendar.MONTH) + 1,
            dayOfMonth = cursor.get(Calendar.DAY_OF_MONTH),
            records = dayRecords,
            imageSource = representativeImage(dayRecords)
        )
        cursor.add(Calendar.DAY_OF_MONTH, 1)
    }
    return result
}

private fun representativeImage(records: List<HistoryItem>): String? {
    records.asSequence()
        .flatMap { (listOfNotNull(it.photoPath) + it.linkedPhotoUris).asSequence() }
        .mapNotNull { it.validImageSource() }
        .firstOrNull()
        ?.let { return it }

    return records.asSequence()
        .flatMap { record ->
            record.playlist.asSequence()
                .sortedByDescending { it.playCount.coerceAtLeast(1) }
                .map { it.artworkUrl }
        }
        .mapNotNull { it.validImageSource() }
        .firstOrNull()
}

private fun String?.validImageSource(): String? {
    val source = this?.trim().orEmpty()
    if (source.isEmpty()) return null
    return source.takeIf { !it.startsWith("/") || File(it).isFile }
}

private fun String.toImageModel(): Any = if (startsWith("/")) File(this) else this

private fun Calendar.clearTimeOfDay() {
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}

private fun startOfDay(timestamp: Long): Long = Calendar.getInstance().run {
    timeInMillis = timestamp
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}
