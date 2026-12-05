package com.example.chatagent.feature.history.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo

@Composable
fun RouteMemoSummary(
    record: HistoryItem,
    onMemoClick: ((RouteMemo) -> Unit)? = null,
    containerColor: Color? = null
) {
    if (record.routeMemos.isEmpty()) return
    val memoColor = containerColor ?: AppCardDefaults.color(inset = true)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "발자국 위치 메모",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        record.routeMemos.forEach { memo ->
            val content: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(memo.text, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = memo.coordinateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (onMemoClick != null) {
                        Icon(
                            imageVector = Icons.Default.EditNote,
                            contentDescription = "발자국 위치 메모 수정",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp).size(18.dp)
                        )
                    }
                }
            }
            if (onMemoClick != null) {
                Surface(
                    onClick = { onMemoClick(memo) },
                    shape = AppCardDefaults.InsetShape,
                    color = memoColor,
                    modifier = Modifier.fillMaxWidth(),
                    content = content
                )
            } else {
                Surface(
                    shape = AppCardDefaults.InsetShape,
                    color = memoColor,
                    modifier = Modifier.fillMaxWidth(),
                    content = content
                )
            }
        }
    }
}
