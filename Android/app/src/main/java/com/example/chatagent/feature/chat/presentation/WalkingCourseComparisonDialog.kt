package com.example.chatagent.feature.chat.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.chatagent.designsystem.theme.BlueStrong
import com.example.chatagent.designsystem.theme.CoralStrong
import com.example.chatagent.designsystem.theme.GrayStrong
import com.example.chatagent.feature.chat.recommendation.*
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.walkmate.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun WalkingCourseComparisonDialog(
    recordId: String, records: List<HistoryItem>, onOpenHistory: ((String) -> Unit)?, onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.course_comparison_title), style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 사용자가 비교를 연 동안만 기록을 분석하고 삭제된 기준 기록은 즉시 알린다.
                    if (records.none { it.id == recordId }) Text(stringResource(R.string.course_record_missing))
                    else key(recordId) { ComparisonContent(recordId, records, onOpenHistory) }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.course_close))
                }
            }
        }
    }
}

@Composable
private fun ComparisonContent(recordId: String, records: List<HistoryItem>, onOpenHistory: ((String) -> Unit)?) {
    var chosenStart by rememberSaveable(recordId) { mutableStateOf<Long?>(null) }
    var direction by rememberSaveable(recordId) { mutableStateOf(CourseLength.LONGER) }
    var courses by remember(records) { mutableStateOf<List<WalkingCourse>?>(null) }
    LaunchedEffect(records) {
        courses = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            records.filter { it.isWalkRecord && it.timestamp <= now }.flatMap {
                ensureActive()
                WalkingCourse.from(it).filter { course -> course.endMillis <= now }
            }
        }
    }
    val available = courses
    if (available == null) {
        Text(stringResource(R.string.course_loading))
        return
    }
    val bases = remember(available, recordId) { available.filter { it.historyId == recordId } }
    val base = bases.firstOrNull { it.startMillis == chosenStart } ?: bases.maxByOrNull { it.lengthMeters }
    if (base == null) {
        Text(stringResource(R.string.course_missing_walk, WalkingCourse.MIN_LENGTH_METERS))
        return
    }
    CourseHeading(base, R.string.course_base)
    if (bases.size > 1) {
        var selecting by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { selecting = true }) { Text(stringResource(R.string.course_choose_base)) }
            DropdownMenu(expanded = selecting, onDismissRequest = { selecting = false }) {
                bases.forEach { section ->
                    DropdownMenuItem(text = { Text("${courseDate(section)} · ${courseStats(section)}") },
                        onClick = {
                            chosenStart = section.startMillis
                            selecting = false
                        })
                }
            }
        }
    }
    key(base.startMillis) {
        var matches by remember(base, available) { mutableStateOf<Map<CourseLength, CourseComparison>?>(null) }
        LaunchedEffect(base, available) {
            matches = withContext(Dispatchers.Default) { SimilarWalkingCourses.compare(base, available) }
        }
        val choices = matches
        when {
            choices == null -> Text(stringResource(R.string.course_loading))
            choices.isEmpty() -> Text(stringResource(R.string.course_no_alternative))
            else -> ComparisonResult(choices, direction, { direction = it }, onOpenHistory)
        }
    }
}

@Composable
private fun ComparisonResult(
    choices: Map<CourseLength, CourseComparison>, direction: CourseLength,
    onDirection: (CourseLength) -> Unit, onOpenHistory: ((String) -> Unit)?
) {
    val selected = if (direction in choices) direction else choices.keys.first()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CourseLength.entries.forEach { length ->
            FilterChip(selected = length == selected, enabled = length in choices, onClick = { onDirection(length) },
                label = { Text(stringResource(if (length == CourseLength.LONGER) R.string.course_longer else R.string.course_shorter)) })
        }
    }
    val match = choices.getValue(selected)
    CourseHeading(match.alternative, R.string.course_candidate)
    Text(stringResource(R.string.course_delta, match.extraMeters.roundToInt(), courseTime(match.extraMillis, signed = true)))
    Text(stringResource(R.string.course_overlap, match.startDistanceMeters.roundToInt(),
        (match.alternativeOverlap * 100).roundToInt()), style = MaterialTheme.typography.bodySmall)
    val routes = remember(match) {
        buildList {
            add(SelectedHistoryRoute(match.base.historyId, match.base.points, GrayStrong.toArgb()))
            add(SelectedHistoryRoute(match.alternative.historyId, match.alternative.points, BlueStrong.toArgb()))
            match.differentParts.forEach { part ->
                add(SelectedHistoryRoute(match.alternative.historyId, part, CoralStrong.toArgb(), showEndpoints = false))
            }
        }
    }
    val overview = remember(match) { match.base.points + match.alternative.points }
    ChatRouteMap(routes, overview, stringResource(R.string.course_map), interactive = true,
        modifier = Modifier.fillMaxWidth().height(210.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Legend(GrayStrong, stringResource(R.string.course_legend_base))
        Legend(BlueStrong, stringResource(R.string.course_legend_shared))
        if (match.differentParts.isNotEmpty()) Legend(CoralStrong, stringResource(R.string.course_legend_new))
    }
    // 사용자가 선택한 대안의 원본 ID로 기존 대화·메모 연결을 연다. 비교만 하는 동안은 대화 대상을 유지한다.
    OutlinedButton(onClick = { onOpenHistory?.invoke(match.alternative.historyId) }, enabled = onOpenHistory != null) {
        Text(stringResource(R.string.course_open_history))
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun CourseHeading(course: WalkingCourse, label: Int) {
    Text(stringResource(label, courseDate(course)), style = MaterialTheme.typography.titleSmall)
    Text(courseStats(course), style = MaterialTheme.typography.bodyMedium)
}

private fun courseDate(course: WalkingCourse) =
    SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(course.startMillis))

@Composable
private fun courseStats(course: WalkingCourse) =
    stringResource(R.string.course_stats, course.lengthMeters.roundToInt(), courseTime(course.durationMillis))

private fun courseTime(millis: Long, signed: Boolean = false): String {
    val seconds = (abs(millis) / 1_000.0).roundToLong()
    val minutes = seconds / 60
    val remainder = seconds % 60
    val sign = if (signed && seconds > 0) (if (millis > 0) "+" else "−") else ""
    return sign + when {
        minutes == 0L -> "${seconds}초"
        remainder == 0L -> "${minutes}분"
        else -> "${minutes}분 ${remainder}초"
    }
}
