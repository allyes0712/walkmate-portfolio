package com.example.chatagent.capability.garden.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import com.example.chatagent.capability.garden.model.GardenCamera
import com.example.chatagent.capability.garden.model.GardenVisualState
import com.example.chatagent.capability.garden.scene.GardenScene
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.designsystem.components.rememberGardenSkyBackground
import com.example.chatagent.designsystem.components.rememberGardenSkyDecorations
import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig

/** Passive garden background. No picking, gestures, navigation or editing is installed. */
@Composable
fun GardenView(
    state: GardenVisualState,
    selectedCharacterId: String,
    modifier: Modifier = Modifier,
    camera: GardenCamera = GardenCamera(),
    isResponsePreparing: Boolean = false,
    onCharacterHeadPositionChanged: (Offset?) -> Unit = {},
) {
    val scene = rememberGardenScene(
        state, selectedCharacterId, camera, isResponsePreparing = isResponsePreparing,
    )
    GardenSceneSurface(
        scene = scene,
        modifier = modifier,
        onFrame = {
            onCharacterHeadPositionChanged(scene.rabbitHeadScreenPosition?.let { Offset(it[0], it[1]) })
        },
    )
}

/** Only a character change replaces the scene; visibility and camera are updated in place. */
@Composable
internal fun rememberGardenScene(
    state: GardenVisualState,
    selectedCharacterId: String,
    camera: GardenCamera = GardenCamera(),
    showSignpost: Boolean = false,
    selectedIndex: Int = -1,
    isResponsePreparing: Boolean = false,
): GardenScene {
    val scene = remember(selectedCharacterId) {
        GardenScene(Actor3DConfig.forCharacter(selectedCharacterId))
    }
    LaunchedEffect(scene, showSignpost) { scene.setSignpostVisible(showSignpost) }
    LaunchedEffect(scene, state, selectedIndex) {
        val objects = state.objects
        scene.setPositions(objects.map { it.x }.toFloatArray(), objects.map { it.z }.toFloatArray())
        scene.setSupports(objects.map { it.support }.toIntArray(), objects.map { it.supportHeight }.toFloatArray(),
            objects.map { it.tableHeight }.toFloatArray(), objects.map { it.tableRadius }.toFloatArray())
        scene.setDecorations(objects.map { it.decorationPath }.toTypedArray())
        scene.setTransforms(objects.map { it.scale }.toFloatArray(), objects.map { it.yawDegrees }.toFloatArray())
        scene.setBoard(objects.map { it.level }.toIntArray(), objects.map { it.kind }.toIntArray(),
            objects.map { it.color }.toIntArray(), selectedIndex)
        scene.setSignpostPosition(state.signpostX, state.signpostZ)
        scene.setSignpostScale(state.signpostScale)
    }
    LaunchedEffect(scene, camera) {
        scene.setCamera(camera.yaw, camera.pitch, camera.zoom)
        scene.setPan(camera.panX, camera.panZ)
        scene.setFramingOffsetY(camera.framingOffsetY)
    }
    LaunchedEffect(scene, isResponsePreparing) { scene.setResponsePreparing(isResponsePreparing) }
    return scene
}

/** Shared surface plumbing. Interactive hosts explicitly supply picking; GardenView never does. */
@Composable
internal fun GardenSceneSurface(
    scene: GardenScene,
    modifier: Modifier = Modifier,
    renderingEnabled: Boolean = true,
    hitTest: ((Float, Float) -> Boolean)? = null,
    onPickedEntity: ((Int) -> Unit)? = null,
    onFrame: () -> Unit = {},
) {
    val sky = rememberGardenSkyBackground()
    val decorations = rememberGardenSkyDecorations()
    Box(modifier) {
        Box(Modifier.fillMaxSize().graphicsLayer().background(sky).then(decorations))
        // FilamentView remembers its scene: recreate its renderer when scene identity changes.
        key(scene) {
            FilamentView(
                modifier = Modifier.fillMaxSize().graphicsLayer(),
                renderingEnabled = renderingEnabled,
                enableTouch = hitTest != null && onPickedEntity != null,
                enableLongPress = false,
                forwardTouchesToUnderlyingView = false,
                dispatchTapToScene = false,
                hitTest = hitTest,
                onPickedEntity = onPickedEntity,
                onPreRender = { _, _ -> onFrame() },
                sceneFactory = { scene },
            )
        }
    }
}
