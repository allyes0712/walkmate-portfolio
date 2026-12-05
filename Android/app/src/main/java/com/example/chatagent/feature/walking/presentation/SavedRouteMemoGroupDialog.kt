package com.example.chatagent.feature.walking.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemoGroup

@Composable
internal fun SavedRouteMemoGroupDialog(
    group: SavedRouteMemoGroup,
    onDismiss: () -> Unit,
    onEdit: (List<SavedRouteMemo>) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("이 근처에 남긴 메모", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                group.entries.groupBy { it.memo.text }.forEach { (text, entries) ->
                    OutlinedCard(onClick = { onEdit(entries) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text, style = MaterialTheme.typography.bodyLarge)
                            Text("${entries.map { it.recordId }.distinct().size}개 기록 · 수정",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("닫기", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
