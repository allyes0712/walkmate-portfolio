package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.app.navigation.AppScreen
import com.example.chatagent.designsystem.theme.StatusColors
import com.example.chatagent.feature.walking.domain.WalkState
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
internal fun WalkOverlayFloatingButton(
    walkState: WalkState,
    currentScreen: AppScreen,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!walkState.isTrackingActive) return
    val latestOnClick by rememberUpdatedState(onClick)
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val screenWidthPx = constraints.maxWidth.toFloat()
        val screenHeightPx = constraints.maxHeight.toFloat()

        val statusBarTopPx = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().let {
            with(density) { it.toPx() }
        }
        val navBarBottomPx = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().let {
            with(density) { it.toPx() }
        }

        var buttonSize by remember { mutableStateOf(IntSize.Zero) }
        val buttonWidthPx = buttonSize.width.toFloat().coerceAtLeast(1f)
        val buttonHeightPx = buttonSize.height.toFloat().coerceAtLeast(1f)

        val minX = with(density) { 12.dp.toPx() }
        val maxX = (screenWidthPx - buttonWidthPx - with(density) { 12.dp.toPx() }).coerceAtLeast(minX)
        val minY = statusBarTopPx + with(density) { 8.dp.toPx() }
        val bottomClearance = when {
            currentScreen == AppScreen.WALKING -> 16.dp
            else -> 96.dp
        }
        val maxY = (screenHeightPx - buttonHeightPx - navBarBottomPx - with(density) { bottomClearance.toPx() }).coerceAtLeast(minY)

        var posX by rememberSaveable { mutableFloatStateOf(-1f) }
        var posY by rememberSaveable { mutableFloatStateOf(-1f) }
        var isDragging by remember { mutableStateOf(false) }

        // 초기 위치는 우측 하단으로 설정
        val currentX = if (posX < 0f) {
            if (screenWidthPx > 0f) maxX else minX
        } else {
            posX.coerceIn(minX, maxX)
        }

        val currentY = if (posY < 0f) {
            maxY
        } else {
            posY.coerceIn(minY, maxY)
        }

        val scale by animateFloatAsState(
            targetValue = if (isDragging) 1.06f else 1.0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "dragScale"
        )

        // [1] 자유 이동 가능한 플로팅 산책 버튼
        if (currentScreen != AppScreen.STATUS && currentScreen != AppScreen.GAME) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = StatusColors.SuccessDark,
                contentColor = Color.White,
                tonalElevation = 4.dp,
                shadowElevation = if (isDragging) 14.dp else 8.dp,
                modifier = Modifier
                    .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
                    .scale(scale)
                    .onSizeChanged { buttonSize = it }
                    .pointerInput(walkState.isTrackingActive, minX, maxX, minY, maxY) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var hasDragged = false
                            var totalDistance = 0f

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break

                                if (change.changedToUp()) {
                                    if (!hasDragged) {
                                        change.consume()
                                        latestOnClick()
                                    }
                                    break
                                }

                                val posChange = change.positionChange()
                                totalDistance += hypot(posChange.x, posChange.y)

                                if (!hasDragged && totalDistance > viewConfiguration.touchSlop) {
                                    hasDragged = true
                                    isDragging = true
                                    if (posX < 0f) posX = currentX
                                    if (posY < 0f) posY = currentY
                                }

                                if (hasDragged) {
                                    change.consume()
                                    val newX = (if (posX < 0f) currentX else posX) + posChange.x
                                    val newY = (if (posY < 0f) currentY else posY) + posChange.y
                                    posX = newX.coerceIn(minX, maxX)
                                    posY = newY.coerceIn(minY, maxY)
                                }
                            }
                            isDragging = false
                        }
                    }
                    .zIndex(50f)
            ) {
                WalkOverlayFloatingButtonLabel(walkState)
            }
        }
    }
}

@Composable
private fun WalkOverlayFloatingButtonLabel(walkState: WalkState) {
    val minutes = walkState.durationSeconds / 60
    val seconds = walkState.durationSeconds % 60
    val timeStr = String.format(Locale.KOREA, "%02d:%02d", minutes, seconds)
    val distStr = if (walkState.totalDistanceMeters >= 1000f) {
        String.format(Locale.KOREA, "%.1fkm", walkState.totalDistanceMeters / 1000f)
    } else "${walkState.totalDistanceMeters.toInt()}m"
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White.copy(alpha = pulseAlpha)))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$timeStr ($distStr)" + (walkState.liveStepCount?.let {
                " · ${String.format(Locale.KOREA, "%,d", it)}걸음"
            } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}
