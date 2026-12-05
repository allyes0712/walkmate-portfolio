package com.example.chatagent.feature.walking.presentation.map

import android.graphics.PointF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.designsystem.theme.Surface
import com.example.chatagent.platform.map.engine.MapLibreCameraSnapshot
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.rendering3d.scene.LocalActor3DConfig
import com.example.chatagent.platform.rendering3d.scene.ActorScene
import com.example.chatagent.platform.rendering3d.scene.ActorState
import com.example.chatagent.platform.rendering3d.scene.Plant3DManager
import com.google.android.gms.maps.model.LatLng
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class WalkingActorPlacement {
    ROAMING,
    CURRENT_POSITION
}

private fun renderAnchorId(point: MapLibreHistoryPoint): String = buildString {
    append(point.id)
    append('@')
    append(point.position.latitude.toBits())
    append(':')
    append(point.position.longitude.toBits())
}

@Composable
internal fun WalkingActorLayer(
    currentPosition: LatLng,
    mapViewProvider: () -> android.view.View?,
    mapCameraProvider: () -> MapLibreCameraSnapshot?,
    toScreenLocation: (LatLng) -> PointF?,
    plantPoints: List<MapLibreHistoryPoint>,
    selectedPointIds: Set<String>,
    synchronizeMapCamera: Boolean,
    actorPlacement: WalkingActorPlacement = WalkingActorPlacement.ROAMING,
    actorBearingDegrees: Float = 0f,
    actorWalking: Boolean = false,
    actorScale: Float = 0.50f,
    plantScaleMultiplier: Float = 1f,
    onPlantClick: (String) -> Unit,
    onRouteTap: ((Float, Float) -> Boolean)? = null,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    val actorConfig = LocalActor3DConfig.current
    val actorScene = remember(actorConfig, actorScale) {
        ActorScene(actorConfig).apply {
            setShowBalls(false)
            setUserScale(actorScale)
        }
    }
    val roamingController = remember { MapAnimalRoamingController() }

    val actorScreenPos =
        remember {
            PointF(-9999f, -9999f)
        }

    var isActorOnScreen by remember {
        mutableStateOf(false)
    }

    var showSpeechBubble by remember {
        mutableStateOf(false)
    }

    var actorSpeechText by remember(actorConfig) {
        mutableStateOf(actorConfig.tapSpeechText)
    }

    var bubbleAnchorX by remember {
        mutableFloatStateOf(0f)
    }

    var bubbleAnchorY by remember {
        mutableFloatStateOf(0f)
    }

    var speechBubbleJob by remember {
        mutableStateOf<Job?>(null)
    }

    val bubbleBounce =
        remember {
            Animatable(1f)
        }

    val actorCenterYOffsetPx =
        with(density) {
            32.dp.toPx()
        }

    val actorHeadOffsetPx =
        with(density) {
            68.dp.toPx()
        }

    fun animateSpeechBubble() {
        coroutineScope.launch {
            bubbleBounce.snapTo(0.7f)
            bubbleBounce.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio =
                        Spring.DampingRatioMediumBouncy,
                    stiffness =
                        Spring.StiffnessMedium
                )
            )
        }
    }

    fun showQuack(
        fromFilament: Boolean
    ) {
        haptic.performHapticFeedback(
            HapticFeedbackType.TextHandleMove
        )

        if (!fromFilament) {
            actorScene.onTap(0f, 0f)
        }

        actorSpeechText = actorConfig.tapSpeechText

        val pos =
            actorScene.actorScreenPosition

        if (pos != null) {
            bubbleAnchorX = pos.x
            bubbleAnchorY = pos.y
        } else {
            bubbleAnchorX = actorScreenPos.x
            bubbleAnchorY = actorScreenPos.y
        }

        animateSpeechBubble()

        speechBubbleJob?.cancel()
        showSpeechBubble = true

        speechBubbleJob =
            coroutineScope.launch {
                delay(1800L)
                showSpeechBubble = false
            }
    }

    DisposableEffect(actorScene) {
        actorScene.setActorEventListener {
                state,
                message ->

            actorSpeechText = message

            haptic.performHapticFeedback(
                HapticFeedbackType.TextHandleMove
            )

            val pos =
                actorScene.actorScreenPosition

            if (pos != null) {
                bubbleAnchorX = pos.x
                bubbleAnchorY = pos.y
            }

            animateSpeechBubble()

            speechBubbleJob?.cancel()
            showSpeechBubble = true

            speechBubbleJob =
                coroutineScope.launch {
                    val delayTime =
                        if (state == ActorState.THROWN) {
                            2400L
                        } else {
                            1800L
                        }

                    delay(delayTime)
                    showSpeechBubble = false
                }
        }

        onDispose {
            speechBubbleJob?.cancel()
            actorScene.setActorEventListener(null)
        }
    }

    var filamentViewportWidthPx by remember {
        mutableIntStateOf(0)
    }

    var filamentViewportHeightPx by remember {
        mutableIntStateOf(0)
    }

    val screenWidthPx =
        filamentViewportWidthPx
            .takeIf { it > 0 }
            ?.toFloat()
            ?: with(density) {
                configuration.screenWidthDp.dp.toPx()
            }

    val plantHitRadiusPx =
        with(density) {
            36.dp.toPx()
        }

    fun isActorHit(touchX: Float, touchY: Float): Boolean {
        if (!isActorOnScreen) return false
        val actorScreen = actorScene.actorScreenPosition
            ?: PointF(
                actorScreenPos.x,
                actorScreenPos.y - actorCenterYOffsetPx
            )
        val dx = touchX - actorScreen.x
        val dy = touchY - actorScreen.y
        val radius = with(density) { 42.dp.toPx() }
        return dx * dx + dy * dy <= radius * radius
    }

    // Recreate the native renderer as well as the scene when the selected actor changes.
    key(actorScene) {
        FilamentView(
            modifier = modifier
                .fillMaxSize()
                .zIndex(1f),
            mapViewProvider = mapViewProvider,
            hitTest = { touchX, touchY ->
                val hitPlant =
                    actorScene.hitTestPlant(
                        touchX,
                        touchY,
                        plantHitRadiusPx
                    ) != null

                isActorHit(touchX, touchY) || hitPlant
            },
            longPressHitTest = ::isActorHit,
            dispatchTapToScene = false,
            onLongPress = { _, _ ->
                showQuack(true)
            },
            onTap = routeTap@ { x, y ->
                if (onRouteTap?.invoke(x, y) == true) return@routeTap
                val tappedPlant =
                    actorScene.hitTestPlant(
                        x,
                        y,
                        plantHitRadiusPx
                    )

                if (tappedPlant != null) {
                    onPlantClick(tappedPlant.selectionId)
                } else if (isActorHit(x, y)) {
                    actorScene.onTap(x, y)
                    showQuack(true)
                }
            },
            onPreRender = {
                    viewportWidth,
                    viewportHeight ->

                if (filamentViewportWidthPx
                    != viewportWidth
                ) {
                    filamentViewportWidthPx =
                        viewportWidth
                }

                if (filamentViewportHeightPx
                    != viewportHeight
                ) {
                    filamentViewportHeightPx =
                        viewportHeight
                }

                val mapCamera = mapCameraProvider()
                if (mapCamera != null) {
                    actorScene.setMapCamera(
                        true,
                        mapCamera.zoom,
                        mapCamera.bearing,
                        mapCamera.tilt
                    )
                } else {
                    actorScene.setMapCamera(false, 0f, 0f, 0f)
                }

                val actorMotion = when (actorPlacement) {
                    WalkingActorPlacement.ROAMING -> roamingController.update(
                        newCenter = currentPosition,
                        nowNanos = System.nanoTime()
                    )
                    WalkingActorPlacement.CURRENT_POSITION -> MapAnimalRoamingController.Snapshot(
                        position = currentPosition,
                        bearingDegrees = actorBearingDegrees,
                        isWalking = actorWalking
                    )
                }
                val screenAnchor =
                    toScreenLocation(
                        actorMotion.position
                    )?.let {
                        it.x to it.y
                    }

                val actorPos =
                    actorScene.actorScreenPosition

                if (actorPos != null) {
                    actorScreenPos.set(
                        actorPos.x,
                        actorPos.y
                    )

                    isActorOnScreen = true

                    if (showSpeechBubble) {
                        bubbleAnchorX = actorPos.x
                        bubbleAnchorY = actorPos.y
                    }
                } else if (screenAnchor != null) {
                    actorScreenPos.set(
                        screenAnchor.first,
                        screenAnchor.second
                    )

                    isActorOnScreen = true

                    if (showSpeechBubble) {
                        bubbleAnchorX =
                            screenAnchor.first

                        bubbleAnchorY =
                            screenAnchor.second
                    }
                } else {
                    isActorOnScreen = false
                }

                if (screenAnchor != null) {
                    val screenHeading = actorMotion.bearingDegrees - (mapCamera?.bearing ?: 0f)
                    val actorYaw = 180f - screenHeading

                    actorScene.setAnchorScreenPosition(
                        screenAnchor.first,
                        screenAnchor.second,
                        actorYaw
                    )

                    actorScene.setExternalWalking(
                        actorMotion.isWalking,
                        actorYaw
                    )

                    actorScene.setUserScale(actorScale)
                }

                if (synchronizeMapCamera) {
                    // Keep every record registered with the 3D manager. The manager
                    // hides distant anchors without deleting their identity, allowing
                    // them to reappear reliably after panning to another neighborhood.
                    val anchors = plantPoints.map { point ->
                            val screen = toScreenLocation(point.position)
                            // MapLibre can transiently return null while its camera
                            // transform is being updated. Keep the anchor identity in
                            // the list so its Filament instance cannot be handed to a
                            // different bush during that single frame.
                            val anchorX = screen?.x ?: Float.NaN
                            val anchorY = screen?.y ?: Float.NaN
                            val isOnScreen = anchorX.isFinite() && anchorY.isFinite() &&
                                anchorX in 0f..viewportWidth.toFloat() &&
                                anchorY in 0f..viewportHeight.toFloat()
                            // A logical record can contribute more than one plant.
                            // Use its exact stable coordinate in the renderer key so
                            // two locations never fight over one Filament instance.
                            Plant3DManager.PlantAnchor(
                                renderAnchorId(point),
                                point.id,
                                anchorX,
                                anchorY,
                                point.count,
                                point.selectionId in selectedPointIds,
                                point.color,
                                point.hasPhotoColor,
                                point.isLandmarkTree,
                                plantScaleMultiplier,
                                isOnScreen
                            )
                        }
                    actorScene.updatePlantAnchors(anchors)
                } else {
                    actorScene.clearPlantAnchors()
                }
            },
            sceneFactory = {
                actorScene
            }
        )
    }

    var bubbleWidthPx by remember {
        mutableIntStateOf(0)
    }

    var bubbleHeightPx by remember {
        mutableIntStateOf(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(4f)
    ) {
        AnimatedVisibility(
            visible =
                showSpeechBubble
                        && isActorOnScreen,
            enter =
                scaleIn(
                    initialScale = 0.35f,
                    transformOrigin =
                        TransformOrigin(
                            0.5f,
                            1f
                        ),
                    animationSpec = spring(
                        dampingRatio =
                            Spring
                                .DampingRatioMediumBouncy,
                        stiffness =
                            Spring
                                .StiffnessMediumLow
                    )
                ) + fadeIn(
                    animationSpec =
                        tween(150)
                ),
            exit =
                scaleOut(
                    targetScale = 0.6f,
                    transformOrigin =
                        TransformOrigin(
                            0.5f,
                            1f
                        ),
                    animationSpec =
                        tween(180)
                ) + fadeOut(
                    animationSpec =
                        tween(180)
                ),
            modifier = Modifier
                .offset {
                    val halfWidth =
                        if (bubbleWidthPx > 0) {
                            bubbleWidthPx / 2f
                        } else {
                            36.dp.toPx()
                        }

                    val height =
                        if (bubbleHeightPx > 0) {
                            bubbleHeightPx.toFloat()
                        } else {
                            42.dp.toPx()
                        }

                    val x =
                        (bubbleAnchorX - halfWidth)
                            .roundToInt()
                            .coerceIn(
                                16,
                                (
                                    screenWidthPx
                                            - bubbleWidthPx
                                            - 16
                                )
                                    .toInt()
                                    .coerceAtLeast(16)
                            )

                    val y =
                        (
                            bubbleAnchorY
                                - actorHeadOffsetPx
                                - height
                        ).roundToInt()

                    IntOffset(x, y)
                }
                .onSizeChanged { size ->
                    bubbleWidthPx =
                        size.width

                    bubbleHeightPx =
                        size.height
                }
        ) {
            ActorSpeechBubble(
                text = actorSpeechText,
                scale = bubbleBounce.value,
                onClick = {
                    showQuack(false)
                }
            )
        }
    }

}

/**
 * 3D 캐릭터를 터치했을 때 나타나는 귀여운 말풍선 컴포저블 ("깡총!")
 */
@Composable
internal fun ActorSpeechBubble(
    text: String = "깡총!",
    scale: Float = 1f,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accentBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val tailBorderWidthPx = with(LocalDensity.current) { 1.5.dp.toPx() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 1.0f)
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.5.dp, accentBorderColor)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }
        // 말풍선 하단 꼬리 (삼각형)
        Canvas(
            modifier = Modifier
                .size(width = 12.dp, height = 7.dp)
                .offset(y = (-1).dp)
        ) {
            val fillPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path = fillPath, color = Surface)

            val borderPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width / 2f, size.height)
                lineTo(size.width, 0f)
            }
            drawPath(
                path = borderPath,
                color = accentBorderColor,
                style = Stroke(width = tailBorderWidthPx)
            )
        }
    }
}
