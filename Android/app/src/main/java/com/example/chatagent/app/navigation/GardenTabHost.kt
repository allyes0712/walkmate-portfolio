package com.example.chatagent.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.chatagent.capability.garden.model.GardenCamera
import com.example.chatagent.capability.garden.presentation.GardenSceneSurface
import com.example.chatagent.capability.garden.presentation.rememberGardenScene
import com.example.chatagent.capability.garden.scene.GardenSignpostAction
import com.example.chatagent.designsystem.theme.rememberAppTypeface
import com.example.chatagent.feature.game.presentation.GardenDragSurface
import com.example.chatagent.feature.home.presentation.GardenHomeBinding
import com.example.chatagent.feature.game.presentation.MergeGardenViewModel
import com.example.chatagent.feature.home.presentation.SignpostActionCenters
import com.example.chatagent.feature.game.presentation.toVisualCamera
import com.example.chatagent.feature.game.presentation.toVisualState

/** The surface stays mounted across tabs. Only controls, camera and frame scheduling change. */
@Composable
internal fun GardenTabHost(
    viewModel: MergeGardenViewModel,
    selectedCharacterId: String,
    homeVisible: Boolean,
    chatVisible: Boolean,
    responsePreparing: Boolean,
    bottomNavigationPadding: Dp,
    onStartWalk: () -> Unit,
    onPlayGame: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (GardenHomeBinding) -> Unit,
) {
    val field = viewModel.garden.field
    val visualState = remember(field) { field.toVisualState() }
    val scene = rememberGardenScene(
        state = visualState,
        selectedCharacterId = selectedCharacterId,
        // Show less foreground in chat while keeping the same front angle and scale.
        camera = if (chatVisible) GardenCamera(framingOffsetY = 0.08) else viewModel.camera.toVisualCamera(),
        showSignpost = homeVisible,
        selectedIndex = if (homeVisible) viewModel.selectedField ?: -1 else -1,
        isResponsePreparing = chatVisible && responsePreparing,
    )
    val binding = remember(scene) { GardenHomeBinding(scene) }
    val density = LocalDensity.current
    val typeface = rememberAppTypeface()
    SideEffect {
        scene.setSignpostTypeface(typeface)
        scene.setSignpostScreenLayout(with(density) { bottomNavigationPadding.toPx() },
            with(density) { 160.dp.toPx() }, with(density) { 44.dp.toPx() })
    }
    GardenDragSurface(
        viewModel = viewModel,
        scene = scene,
        layout = binding.layout,
        modifier = modifier,
        enabled = homeVisible,
        hapticsEnabled = viewModel.gameHapticsEnabled,
        onRabbitTap = { binding.onCharacterTap() },
    ) { dragged ->
        SideEffect { binding.dragged = dragged }
        val visible = homeVisible || chatVisible
        GardenSceneSurface(
            scene = scene,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (visible) 1f else 0f },
            renderingEnabled = visible,
            hitTest = if (homeVisible) scene::isSignpostAtScreen else null,
            onPickedEntity = if (homeVisible) { entity ->
                when (scene.signpostActionForEntity(entity)) {
                    GardenSignpostAction.WALK -> onStartWalk()
                    GardenSignpostAction.GAME -> onPlayGame()
                    null -> Unit
                }
            } else null,
            onFrame = {
                binding.characterHead = scene.rabbitHeadScreenPosition?.let { Offset(it[0], it[1]) }
                binding.signpostCenters = scene.signpostActionScreenPositions()?.let {
                    SignpostActionCenters(Offset(it[0], it[1]), Offset(it[2], it[3]))
                }
            },
        )
        Box(Modifier.fillMaxSize()) { content(binding) }
    }
}
