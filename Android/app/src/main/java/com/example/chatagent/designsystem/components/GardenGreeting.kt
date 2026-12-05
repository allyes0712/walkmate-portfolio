package com.example.chatagent.designsystem.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Stable
class GardenGreetingState {
    var text by mutableStateOf<String?>(null)
        private set
    var styledText by mutableStateOf<AnnotatedString?>(null)
        private set
    internal var event by mutableIntStateOf(0)
        private set
    fun greet(messages: List<String>) {
        val choices = messages.filter { it.isNotBlank() }.distinct()
        if (choices.isEmpty()) return
        text = choices.filter { it != text }.ifEmpty { choices }.random()
        styledText = null
        event++
    }
    fun greetWithColorRecommendation(messages: List<String>, name: String, color: Color) {
        val recommendation = buildAnnotatedString {
            append("오늘의 색은 ")
            withStyle(SpanStyle(color = color)) { append(name) }
            append("이야! 찾으러 가볼래?")
        }
        val choices = messages.filter { it.isNotBlank() }.distinct().map { AnnotatedString(it) } +
            List(3) { recommendation }
        val chosen = choices.filter { it.text != text }.ifEmpty { choices }.random()
        styledText = chosen
        text = chosen.text
        event++
    }
    fun greetWithColorFound(name: String, color: Color) {
        val choices = listOf(
            "오늘의 색 ",
            "찾았다! 오늘의 ",
            "멋져! 오늘의 색 "
        ).mapIndexed { index, prefix ->
            buildAnnotatedString {
                append(prefix)
                withStyle(SpanStyle(color = color)) { append(name) }
                append(when (index) {
                    0 -> "을 찾았구나! 정말 잘했어!"
                    1 -> "을 찾아줘서 고마워!"
                    else -> " 찾기 성공이야!"
                })
            }
        }
        val chosen = choices.filter { it.text != text }.ifEmpty { choices }.random()
        styledText = chosen
        text = chosen.text
        event++
    }
    internal fun clear() { text = null; styledText = null }
}

@Composable
fun rememberGardenGreetingState(): GardenGreetingState {
    val state = remember { GardenGreetingState() }
    LaunchedEffect(state.event) {
        if (state.text != null) { delay(2500); state.clear() }
    }
    return state
}

/** Temporary, non-interactive bubble; it never enters chat history or captures garden gestures. */
@Composable
fun GardenGreeting(state: GardenGreetingState, headPosition: Offset?, modifier: Modifier = Modifier) {
    val text = state.text ?: return
    val head = headPosition?.takeIf { it.x.isFinite() && it.y.isFinite() } ?: return
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val bubbleColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val gap = with(density) { 12.dp.toPx() }
        if (head.x !in 0f..width || head.y !in 0f..height) return@BoxWithConstraints
        val bubbleLeft = (head.x - size.width / 2f)
            .coerceIn(0f, (width - size.width).coerceAtLeast(0f))
        val bubbleTop = (head.y - size.height - gap)
            .coerceIn(0f, (height - size.height).coerceAtLeast(0f))
        Box(modifier = Modifier.widthIn(max = 240.dp).onSizeChanged { size = it }
            .offset {
                IntOffset(bubbleLeft.roundToInt(), bubbleTop.roundToInt())
            }.drawBehind {
                val tip = head - Offset(bubbleLeft.roundToInt().toFloat(), bubbleTop.roundToInt().toFloat())
                val body = Path().apply {
                    addRoundRect(RoundRect(Rect(Offset.Zero, this@drawBehind.size), CornerRadius(18.dp.toPx())))
                }
                if (tip.y <= this.size.height) {
                    drawPath(body, bubbleColor)
                    return@drawBehind
                }
                val halfBase = 7.dp.toPx()
                val margin = minOf(18.dp.toPx() + halfBase, this.size.width / 2f)
                val baseX = tip.x.coerceIn(margin, this.size.width - margin)
                val tail = Path().apply {
                    moveTo(baseX - halfBase, this@drawBehind.size.height - 2.dp.toPx())
                    lineTo(tip.x, tip.y)
                    lineTo(baseX + halfBase, this@drawBehind.size.height - 2.dp.toPx())
                    close()
                }
                // One silhouette avoids a body shadow or seam across the tail's base.
                drawPath(Path.combine(PathOperation.Union, body, tail), bubbleColor)
            }.testTag("rabbitGreeting").semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(state.styledText ?: AnnotatedString(text), modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
