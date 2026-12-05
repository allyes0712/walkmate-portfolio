package com.example.chatagent.feature.chat.presentation.avatar

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.chat.presentation.ChatContent
import com.example.chatagent.feature.chat.presentation.ChatViewModel

/** 날짜 아래부터 캐릭터 머리 위까지 대화를 표시하고 입력창은 화면 하단에 둔다. */
@Composable
internal fun AvatarChat(
    viewModel: ChatViewModel,
    conversationTop: Dp,
    characterHeadPosition: Offset?,
    modifier: Modifier = Modifier,
    onInputTop: (Float) -> Unit = {}
) {
    val density = LocalDensity.current
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier = modifier.fillMaxSize().onGloballyPositioned {
        originInRoot = it.positionInRoot()
    }) {
        val top = conversationTop.coerceIn(0.dp, maxHeight)
        val headY = characterHeadPosition?.let { with(density) { it.y.toDp() } }
            ?: (maxHeight * 0.55f)
        val conversationHeight = (headY - top - 12.dp)
            .coerceIn(0.dp, maxHeight - top)
        ChatContent(
            viewModel = viewModel,
            conversationHeight = conversationHeight,
            characterPosition = characterHeadPosition?.plus(originInRoot),
            onInputTop = { onInputTop(it - originInRoot.y - with(density) { 16.dp.toPx() }) },
            modifier = Modifier.fillMaxSize().padding(top = top)
        )
    }
}
