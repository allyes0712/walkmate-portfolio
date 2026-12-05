package com.example.chatagent.feature.walking.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.history.domain.stay.StayPlaceSuggestion
import com.example.chatagent.feature.history.domain.stay.StayPlaceDay
import com.example.chatagent.feature.history.domain.stay.StayPlaceMemoTarget
import com.example.chatagent.feature.history.domain.RouteMemo
import com.google.android.gms.maps.model.LatLng
import java.util.Locale
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class RouteMemoEditorTarget(
    val recordId: String,
    val position: LatLng,
    val memo: RouteMemo? = null,
    val suggestedStaySeconds: Double? = null,
    val batchTargets: List<StayPlaceMemoTarget> = emptyList(),
    val stayDays: List<StayPlaceDay> = emptyList(),
    val savedMemoTargets: List<SavedRouteMemo> = emptyList(),
    val stayPoints: List<StayPlaceSuggestion> = emptyList()
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun RouteMemoBottomSheet(
    target: RouteMemoEditorTarget,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onHideSuggestion: ((String) -> Unit)? = null,
    selectedStayDate: LocalDate? = null,
    onStayDayClick: (StayPlaceDay) -> Unit = {}
) {
    var draft by rememberSaveable(target.recordId, target.position, target.memo?.id) {
        mutableStateOf(target.memo?.text.orEmpty())
    }
    var showHideReason by rememberSaveable(target.recordId, target.position) { mutableStateOf(false) }
    if (showHideReason && onHideSuggestion != null) {
        HideStaySuggestionDialog(isSaving, onDismiss = { showHideReason = false }, onHide = onHideSuggestion)
        return
    }
    val currentSaving by rememberUpdatedState(isSaving)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value -> !currentSaving || value != SheetValue.Hidden }
    )
    val sheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.5f
    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        scrimColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().height(sheetHeight).navigationBarsPadding().padding(horizontal = 24.dp)
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.width(32.dp).height(4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(2.dp)))
            }
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.EditNote, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
                Text("발자국 위치 메모", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (target.stayDays.isNotEmpty()) {
                    val dateFormat = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREA)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("날짜별 체류시간", style = MaterialTheme.typography.titleSmall)
                            target.stayDays.forEach { day ->
                                val seconds = day.observedSeconds.toLong()
                                val selected = selectedStayDate == day.date
                                Surface(
                                    onClick = { onStayDayClick(day) },
                                    enabled = !isSaving,
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                ) {
                                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalAlignment = Alignment.Top) {
                                            Text(day.date.format(dateFormat), modifier = Modifier.weight(1f),
                                                style = MaterialTheme.typography.bodyMedium)
                                            Text("${seconds / 60}분 ${seconds % 60}초", style = MaterialTheme.typography.bodyMedium)
                                        }
                                        Text(if (selected) "경로 표시 중 · 다시 누르면 해제" else "지도에서 경로 보기",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            val totalSeconds = target.stayDays.sumOf { it.observedSeconds }.toLong()
                            Row(modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("총 체류시간", modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall)
                                Text("${totalSeconds / 60}분 ${totalSeconds % 60}초",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                } else {
                    Text(String.format(Locale.US, "%.6f, %.6f", target.position.latitude, target.position.longitude),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge,
                    shape = MaterialTheme.shapes.medium,
                    label = { Text("위치 메모", style = MaterialTheme.typography.bodyMedium) },
                    placeholder = { Text("예: 그늘과 벤치가 있어 쉬기 좋았어요.",
                        style = MaterialTheme.typography.bodyMedium) },
                    minLines = 3,
                    maxLines = 6
                )
                val linkedRecordCount = if (target.savedMemoTargets.isNotEmpty())
                    target.savedMemoTargets.map { it.recordId }.distinct().size else target.batchTargets.size
                if (linkedRecordCount > 0) {
                    Text("이 장소에 연결된 ${linkedRecordCount}개 기록에 함께 반영됩니다.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onHideSuggestion != null) {
                    TextButton(enabled = !isSaving, onClick = { showHideReason = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("이 장소 제안 숨기기", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (target.memo != null) TextButton(
                    enabled = !isSaving, onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("삭제", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                }
                TextButton(enabled = !isSaving, onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("취소", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    enabled = draft.isNotBlank() && !isSaving,
                    onClick = { onSave(draft.trim()) },
                    modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 96.dp)
                ) {
                    Text(if (isSaving) "저장 중…" else "저장", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
