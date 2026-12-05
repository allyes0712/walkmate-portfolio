package com.example.chatagent.feature.chat.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.chat.presentation.avatar.AvatarChat

/** Chat owns its UI; the garden supplies only a passive background and character position. */
@Composable
fun ChatScreen(
    characterHeadPosition: Offset?,
    viewModel: ChatViewModel,
    bottomNavigationPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().testTag("chatScreen")) {
        AvatarChat(
            viewModel = viewModel,
            conversationTop = 8.dp,
            characterHeadPosition = characterHeadPosition,
            modifier = Modifier.padding(bottom = bottomNavigationPadding),
        )
    }
}
