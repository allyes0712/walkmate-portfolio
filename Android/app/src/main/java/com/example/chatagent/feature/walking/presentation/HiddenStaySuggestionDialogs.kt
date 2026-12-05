package com.example.chatagent.feature.walking.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.stay.HiddenStaySuggestion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun HideStaySuggestionDialog(isSaving: Boolean, onDismiss: () -> Unit, onHide: (String) -> Unit) {
    val reasons = listOf("신호등·횡단보도 대기", "정류장·줄서기 대기", "GPS 위치 오류", "기타")
    var selected by rememberSaveable { mutableStateOf(reasons.first()) }
    var detail by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("체류 제안 숨기기", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("이 장소의 현재 제안만 숨깁니다. 새 방문의 제안은 다시 나타날 수 있어요.",
                    style = MaterialTheme.typography.bodyLarge)
                Column(Modifier.selectableGroup()) {
                    reasons.forEach { reason ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected == reason, enabled = !isSaving, role = Role.RadioButton,
                                onClick = { selected = reason }), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected == reason, onClick = null, enabled = !isSaving)
                            Spacer(Modifier.width(12.dp))
                            Text(reason, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                OutlinedTextField(detail, { detail = it }, enabled = !isSaving, modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge, shape = MaterialTheme.shapes.medium,
                    label = { Text(if (selected == "기타") "숨기는 이유" else "추가 설명 (선택)", style = MaterialTheme.typography.bodyMedium) },
                    minLines = 2, maxLines = 4)
            }
        },
        confirmButton = {
            Button(enabled = !isSaving && (selected != "기타" || detail.isNotBlank()),
                modifier = Modifier.heightIn(min = 48.dp), onClick = {
                    onHide(if (selected == "기타") detail.trim() else selected + detail.trim().takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty())
                }) { Text(if (isSaving) "저장 중…" else "숨기기", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("취소", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
internal fun HiddenStaySuggestionsDialog(
    items: List<HiddenStaySuggestion>, isSaving: Boolean, onDismiss: () -> Unit, onRestore: (String) -> Unit
) {
    val dateFormat = SimpleDateFormat("yyyy년 M월 d일", Locale.KOREA)
    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("숨긴 체류 제안", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (items.isEmpty()) Text("숨긴 제안이 없습니다.", style = MaterialTheme.typography.bodyLarge)
                items.sortedByDescending { it.hiddenAt }.forEach { item ->
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(item.reason, style = MaterialTheme.typography.bodyLarge)
                            Text("${dateFormat.format(Date(item.hiddenAt))} · ${item.recordIds.size}개 기록의 제안",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(enabled = !isSaving, onClick = { onRestore(item.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("다시 표시", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("닫기", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
