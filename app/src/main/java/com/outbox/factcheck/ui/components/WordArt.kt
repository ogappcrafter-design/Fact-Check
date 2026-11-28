package com.outbox.factcheck.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import com.outbox.factcheck.ui.theme.Display
import com.outbox.factcheck.ui.theme.FC

/**
 * Word-art title: layered glow, chromatic-aberration outlines, a moving gradient fill,
 * and (optionally) a scan-beam wipe that reveals it. Never plain header text.
 */
@Composable
fun WordArt(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 34.sp,
    colors: List<Color> = listOf(FC.Cyan, Color.White, FC.Magenta, FC.Violet, FC.Cyan),
    reveal: Boolean = false,
    revealDelayMs: Int = 0,
    letterSpacing: TextUnit = (fontSize.value * 0.12f).sp
) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontFamily = Display, fontWeight = FontWeight.Black, fontSize = fontSize, letterSpacing = letterSpacing)
    val layout = remember(text, fontSize, letterSpacing) { measurer.measure(text, style) }
    val density = LocalDensity.current
    val wDp = with(density) { layout.size.width.toDp() } + 12.dp
    val hDp = with(density) { layout.size.height.toDp() } + 12.dp

    val inf = rememberInfiniteTransition(label = "wordart")
    val shimmer by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(3800, easing = LinearEasing)), label = "shimmer")
    val flicker by inf.animateFloat(0.75f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "flicker")

    val wipe = remember { Animatable(if (reveal) 0f else 1f) }
    LaunchedEffect(reveal, text) {
        if (reveal) {
            wipe.snapTo(0f)
            kotlinx.coroutines.delay(revealDelayMs.toLong())
            wipe.animateTo(1f, tween(1300, easing = FastOutSlowInEasing))
        }
    }

    Canvas(modifier.size(wDp, hDp)) {
        val pad = 6.dp.toPx()
        val w = layout.size.width.toFloat()
        val revealX = pad + w * wipe.value
        val sweep = w * 2f
        val fill = Brush.linearGradient(
            colors = colors,
            start = Offset(-sweep + sweep * 2f * shimmer, 0f),
            end = Offset(sweep * 2f * shimmer, layout.size.height.toFloat())
        )
        clipRect(right = revealX) {
            translate(pad, pad) {
                // Soft outer glow
                drawText(layout, color = FC.Cyan.copy(alpha = 0.55f * flicker), shadow = Shadow(FC.Cyan, Offset.Zero, 28f))
                // Chromatic outlines
                translate(-2.2f, 0f) { drawText(layout, color = FC.Magenta.copy(alpha = 0.7f), drawStyle = Stroke(width = 2.2f)) }
                translate(2.2f, 0f) { drawText(layout, color = FC.Cyan.copy(alpha = 0.7f), drawStyle = Stroke(width = 2.2f)) }
                // Gradient face
                drawText(layout, brush = fill)
                // Inner highlight stroke
                drawText(layout, color = Color.White.copy(alpha = 0.35f), drawStyle = Stroke(width = 1f))
            }
        }
        if (reveal && wipe.value < 1f) {
            val beam = Brush.horizontalGradient(listOf(Color.Transparent, FC.Cyan.copy(alpha = 0.9f), Color.White, Color.Transparent), startX = revealX - 26f, endX = revealX + 6f)
            drawRect(beam, topLeft = Offset(revealX - 26f, 0f), size = androidx.compose.ui.geometry.Size(32f, size.height))
        }
    }
}
