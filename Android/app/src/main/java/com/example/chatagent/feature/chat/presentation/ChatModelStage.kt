package com.example.chatagent.feature.chat.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.feature.chat.scene.ChatModelScene

/** Chat-only model scene with its own camera, lighting, and animation. */
@Composable
internal fun ChatModelStage(
    isPreparingResponse: Boolean,
    groundScreenFraction: Float,
    modifier: Modifier = Modifier
) {
    val scene = remember { ChatModelScene() }
    SideEffect {
        scene.setResponsePreparing(isPreparingResponse)
        scene.setGroundScreenFraction(groundScreenFraction)
    }
    FilamentView(
        modifier = modifier,
        enableTouch = true,
        enableLongPress = false,
        forwardTouchesToUnderlyingView = false,
        hitTest = { _, _ -> true },
        onPickedEntity = scene::onEntityTapped,
        sceneFactory = { scene }
    )
}
