package com.example.chatagent.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.chatagent.platform.rendering3d.scene.GardenSceneTime
import kotlinx.coroutines.delay
import kotlin.random.Random

private val daySky = listOf(Color(0xFF9BD5F5), Color(0xFFEAF7FF))
private val sunsetSky = listOf(Color(0xFFAACDEB), Color(0xFFF4C5A4))
private val nightSky = listOf(Color(0xFF14233F), Color(0xFF304665))

internal fun gardenSkyColors(hour: Float): List<Color> {
    fun blend(from: List<Color>, to: List<Color>, fraction: Float) =
        from.zip(to) { a, b -> lerp(a, b, fraction.coerceIn(0f, 1f)) }
    return when {
        hour < 6f -> nightSky
        hour < 7f -> blend(nightSky, daySky, hour - 6f)
        hour < 17f -> daySky
        hour < 18f -> blend(daySky, sunsetSky, hour - 17f)
        hour < 19f -> blend(sunsetSky, nightSky, hour - 18f)
        else -> nightSky
    }
}

internal fun gardenStarOpacity(hour: Float): Float = when {
    hour < 6f -> 1f
    hour < 7f -> 7f - hour
    hour < 18f -> 0f
    hour < 19f -> hour - 18f
    else -> 1f
}

internal fun gardenCloudOpacity(hour: Float): Float = when {
    hour < 6f -> 0f
    hour < 7f -> hour - 6f
    hour < 18f -> 1f
    hour < 19f -> 19f - hour
    else -> 0f
}

@Composable
private fun rememberGardenSkyPhase(): Float {
    var phase by remember { mutableStateOf(GardenSceneTime.currentHour()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                phase = GardenSceneTime.currentHour()
                delay(60_000L)
            }
        }
    }
    return phase
}

/** Shared seasonal sky palette, refreshed on resume and every minute. */
@Composable
fun rememberGardenSkyBackground(): Brush {
    val phase = rememberGardenSkyPhase()
    return remember(phase) { Brush.verticalGradient(gardenSkyColors(phase)) }
}

/** Uses the same seasonal phase as the sky, including resume and minute updates. */
@Composable
fun rememberGardenDarkSky(): Boolean = gardenStarOpacity(rememberGardenSkyPhase()) >= .5f

private data class GardenStar(val x: Float, val y: Float, val radius: Float, val brightness: Float)

private data class GardenCloud(val x: Float, val y: Float, val width: Float, val periodSeconds: Float)

internal fun gardenCloudX(initialX: Float, elapsedSeconds: Float, periodSeconds: Float): Float {
    val span = 1.5f
    val shifted = initialX + .25f - elapsedSeconds / periodSeconds * span
    return ((shifted % span + span) % span) - .25f
}

/** Draw behind the transparent 3D surface so terrain and models obscure sky decorations. */
@Composable
fun rememberGardenSkyDecorations(): Modifier {
    val phase = rememberGardenSkyPhase()
    val opacity = gardenStarOpacity(phase)
    val cloudOpacity = gardenCloudOpacity(phase)
    val cloudColor = lerp(Color.White, Color(0xFFFFE5CF), ((phase - 17f) / 1f).coerceIn(0f, 1f))
    val clouds = remember {
        listOf(GardenCloud(.25f, .22f, .24f, 180f), GardenCloud(.80f, .45f, .28f, 240f))
    }
    val driftSeconds = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, cloudOpacity > 0f) {
        if (cloudOpacity <= 0f) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previousTick = android.os.SystemClock.elapsedRealtime()
            while (true) {
                // The drift is subpixel at this cadence; leave frame callbacks to the 3D renderer.
                delay(50L)
                val now = android.os.SystemClock.elapsedRealtime()
                driftSeconds.floatValue = (driftSeconds.floatValue +
                    ((now - previousTick) / 1000f).coerceAtMost(.1f)) % 720f
                previousTick = now
            }
        }
    }
    val stars = remember {
        val random = Random(7381)
        List(80) {
            GardenStar(random.nextFloat(), random.nextFloat(),
                0.55f + random.nextFloat() * 0.6f, 0.4f + random.nextFloat() * 0.5f)
        }
    }
    return remember(opacity, cloudOpacity, cloudColor, stars, clouds) {
        Modifier.graphicsLayer {
            translationX = if (cloudOpacity > 0f) -size.width * 1.5f *
                ((driftSeconds.floatValue % 180f) / 180f) else 0f
        }.drawBehind {
            if (cloudOpacity > 0f) clouds.forEach { cloud ->
                for (copy in 0..1) {
                    val width = size.width * cloud.width
                    val height = width * .38f
                    val centerX = cloud.x + copy * 1.5f
                    val left = size.width * centerX - width / 2f
                    val top = size.height * cloud.y
                    // Draw all lobes in one path to avoid dark seams where translucent ovals overlap.
                    val path = Path().apply {
                        addOval(Rect(left, top + height * .36f, left + width, top + height))
                        addOval(Rect(left + width * .13f, top + height * .18f,
                            left + width * .47f, top + height * .92f))
                        addOval(Rect(left + width * .32f, top,
                            left + width * .72f, top + height * .98f))
                        addOval(Rect(left + width * .61f, top + height * .24f,
                            left + width * .90f, top + height * .95f))
                    }
                    drawPath(path, Brush.verticalGradient(
                        listOf(cloudColor.copy(alpha = .80f * cloudOpacity),
                            cloudColor.copy(alpha = .48f * cloudOpacity)),
                        startY = top, endY = top + height))
                }
            }
            if (opacity > 0f) stars.forEach { star ->
                drawCircle(Color.White.copy(alpha = opacity * star.brightness),
                    radius = star.radius * density,
                    center = Offset(star.x * size.width, star.y * size.height))
            }
        }
    }
}
