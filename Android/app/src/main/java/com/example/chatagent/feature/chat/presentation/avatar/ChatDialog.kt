package com.example.chatagent.feature.chat.presentation.avatar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.chatagent.feature.chat.presentation.ChatContent
import com.example.chatagent.feature.chat.presentation.ChatViewModel

@Composable
internal fun ChatDialog(viewModel: ChatViewModel, onDismiss: () -> Unit) {
    fun dismissAndQueueSummary() {
        viewModel.queueConversationSummaryOnExit()
        onDismiss()
    }
    Dialog(
        onDismissRequest = ::dismissAndQueueSummary,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 12.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("채팅", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = ::dismissAndQueueSummary) {
                        Icon(Icons.Default.Close, contentDescription = "채팅 닫기")
                    }
                }
                ChatContent(modifier = Modifier.weight(1f), viewModel = viewModel)
            }
        }
    }
}
