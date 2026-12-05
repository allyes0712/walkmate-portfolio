package com.example.chatagent.feature.history.presentation

import android.widget.Toast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.designsystem.components.PhotoColorPickerDialog

@Composable
internal fun HistoryDeleteDialog(
    record: HistoryItem?,
    onDismiss: () -> Unit,
    onConfirm: (HistoryItem) -> Unit
) {
    if (record == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        },
        title = { Text("기록 삭제") },
        text = { Text("이 위치 및 미디어 기록을 삭제하시겠습니까?") },
        confirmButton = {
            Button(
                onClick = { onConfirm(record) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("삭제") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
internal fun HistoryMemoDialog(
    record: HistoryItem?,
    memo: String,
    onMemoChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (HistoryItem) -> Unit
) {
    if (record == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
        title = { Text("메모 추가/수정") },
        text = {
            OutlinedTextField(
                value = memo,
                onValueChange = onMemoChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("메모") },
                placeholder = { Text("이 기록에 남길 메모를 입력하세요") },
                minLines = 3,
                maxLines = 6
            )
        },
        confirmButton = { Button(onClick = { onSave(record) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
internal fun HistoryPhotoProcessingDialog(visible: Boolean) {
    if (!visible) return
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.padding(24.dp)
        ) {
            Row(
                modifier = Modifier.padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "사진 색상 분석 및 수채화 테마 생성 중...",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
internal fun HistoryColorPickerDialogs(
    uiState: HistoryUiState,
    onUpdateRecord: (HistoryItem) -> Unit,
    onDiscardPhoto: () -> Unit
) {
    val context = LocalContext.current

    uiState.eyedropperRecordTarget?.let { target ->
        PhotoColorPickerDialog(
            photoPath = target.photoPath,
            initialColorHex = target.defaultHex,
            onDismissRequest = {
                if (target.record.photoPath == null) {
                    onUpdateRecord(
                        target.record.copy(
                            photoPath = target.photoPath,
                            themeMapJson = target.theme?.mapStyleJson,
                            accentColorHex = target.defaultHex
                        )
                    )
                    Toast.makeText(
                        context,
                        "기록에 사진이 추가되었습니다. (기본 추천색 적용)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                if (target.record.photoPath != null) onDiscardPhoto()
                uiState.eyedropperRecordTarget = null
            },
            onColorConfirmed = { chosenHex ->
                onUpdateRecord(
                    target.record.copy(
                        photoPath = target.photoPath,
                        themeMapJson = target.theme?.mapStyleJson ?: target.record.themeMapJson,
                        accentColorHex = chosenHex
                    )
                )
                uiState.eyedropperRecordTarget = null
                Toast.makeText(
                    context,
                    "기록 사진 및 대표색($chosenHex)이 저장되었습니다!",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

}
