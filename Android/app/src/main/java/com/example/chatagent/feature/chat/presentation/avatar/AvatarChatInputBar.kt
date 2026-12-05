package com.example.chatagent.feature.chat.presentation.avatar

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.chatagent.feature.chat.presentation.ChatInputBar

@Composable
internal fun AvatarChatInputBar(
    inputText: String,
    isGenerating: Boolean,
    isMemoryProcessing: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    ChatInputBar(
        inputText = inputText,
        isGenerating = isGenerating,
        isMemoryProcessing = isMemoryProcessing,
        onInputChange = onInputChange,
        onSend = onSend,
        onStop = onStop,
        modifier = modifier
    )
}
