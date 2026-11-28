package com.outbox.factcheck.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outbox.factcheck.ui.theme.Display
import com.outbox.factcheck.ui.theme.FC
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Living background: deep gradient, faint forensic grid, drifting particles. */
@Composable
fun Backdrop(modifier: Modifier = Modifier, intensity: Float = 1f, content: @Composable BoxScope.() -> Unit = {}) {
    val inf = rememberInfiniteTransition(label = "bg")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "t")
    val particles = remember { List(46) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    Box(modifier.fillMaxSize().background(FC.Void)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF1A1F3D), FC.Void), center = Offset(size.width * 0.5f, size.height * 0.18f), radius = size.maxDimension * 0.8f))
            drawRect(Brush.radialGradient(listOf(FC.Magenta.copy(alpha = 0.10f * intensity), Color.Transparent), center = Offset(size.width * (0.2f + 0.6f * t), size.height * 0.85f), radius = size.minDimension * 0.9f))
            val step = 42.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(FC.Cyan.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, size.height)); x += step }
            var y = (t * step * 4) % step
            while (y < size.height) { drawLine(FC.Cyan.copy(alpha = 0.035f), Offset(0f, y), Offset(size.width, y)); y += step }
            for ((px, py, s) in particles) {
                val a = 2 * PI * (t + s)
                val cx = (px + 0.02f * sin(a).toFloat()) * size.width
                val cy = ((py - t * (0.3f + s * 0.4f)) % 1f + 1f) % 1f * size.height
                drawCircle(if (s > 0.7f) FC.Magenta.copy(alpha = 0.5f * intensity) else FC.Cyan.copy(alpha = 0.45f * intensity), radius = 1.2f + s * 2.4f, center = Offset(cx, cy))
            }
        }
        content()
    }
}

/** Frosted-glass panel with a neon hairline. */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    accent: Color = FC.Cyan,
    padding: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val haptic = LocalHapticFeedback.current
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xCC161B36), Color(0xB30B0E1A))))
            .border(1.dp, Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent, accent.copy(alpha = 0.25f))), shape)
            .let { if (onClick != null) it.clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() } else it }
            .padding(padding),
        content = content
    )
}

/** Big glowing pill button with press-squash and haptics. */
@Composable
fun NeonButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = FC.Cyan,
    filled: Boolean = true,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "press")
    val inf = rememberInfiniteTransition(label = "glow")
    val glow by inf.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "g")
    val shape = RoundedCornerShape(50)
    val c = if (enabled) color else FC.Muted
    Row(
        modifier
            .scale(scale)
            .drawBehind {
                if (filled && enabled) drawRoundRect(c.copy(alpha = glow * 0.35f), topLeft = Offset(-6f, -6f), size = androidx.compose.ui.geometry.Size(size.width + 12f, size.height + 12f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
            }
            .clip(shape)
            .background(if (filled) Brush.horizontalGradient(listOf(c, c.copy(alpha = 0.75f), FC.Violet.copy(alpha = if (enabled) 0.9f else 0.3f))) else Brush.horizontalGradient(listOf(Color(0x22FFFFFF), Color(0x11FFFFFF))))
            .border(1.dp, c.copy(alpha = if (filled) 0.0f else 0.7f), shape)
            .clickable(interactionSource = src, indication = null, enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick()
            }
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (filled) FC.Void else c, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = if (filled) FC.Void else c)
    }
}

/** Circular score readout. */
@Composable
fun ScoreBadge(score: Int, modifier: Modifier = Modifier, diameter: Dp = 46.dp) {
    val c = FC.scoreColor(score)
    val sweep by animateFloatAsState(score / 100f, tween(900), label = "score")
    Box(modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 3.5.dp.toPx()
            drawCircle(Color(0xCC05060B))
            drawArc(c.copy(alpha = 0.18f), 0f, 360f, false, style = Stroke(sw))
            drawArc(Brush.sweepGradient(listOf(c, FC.Violet, c)), -90f, 360f * sweep, false, style = Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        Text("$score", fontFamily = Display, fontWeight = FontWeight.Black, fontSize = (diameter.value * 0.32f).sp, color = c)
    }
}

@Composable
fun Chip(text: String, color: Color = FC.Cyan, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** Animated lens/reticle used on intro, empty states and while scanning. */
@Composable
fun Reticle(modifier: Modifier = Modifier, active: Boolean = true, color: Color = FC.Cyan) {
    val inf = rememberInfiniteTransition(label = "reticle")
    val spin by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(if (active) 6000 else 18000, easing = LinearEasing)), label = "spin")
    val beam by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse), label = "beam")
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(color.copy(alpha = 0.08f), r)
        drawCircle(color.copy(alpha = 0.7f), r * 0.96f, style = Stroke(2.dp.toPx()))
        for (i in 0 until 12) {
            val a = Math.toRadians((spin + i * 30).toDouble())
            val inner = r * 0.82f; val outer = r * 0.92f
            drawLine(color.copy(alpha = if (i % 3 == 0) 0.9f else 0.35f), Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()), Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()), strokeWidth = 2.dp.toPx())
        }
        drawArc(FC.Magenta.copy(alpha = 0.8f), -spin * 1.6f, 70f, false, topLeft = Offset(c.x - r * 0.68f, c.y - r * 0.68f), size = androidx.compose.ui.geometry.Size(r * 1.36f, r * 1.36f), style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawCircle(color.copy(alpha = 0.5f), r * 0.45f, style = Stroke(1.dp.toPx()))
        if (active) {
            val y = c.y - r * 0.8f + beam * r * 1.6f
            val half = kotlin.math.sqrt((r * 0.8f) * (r * 0.8f) - (y - c.y) * (y - c.y)).coerceAtLeast(0f)
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), startX = c.x - half, endX = c.x + half), Offset(c.x - half, y), Offset(c.x + half, y), strokeWidth = 2.dp.toPx())
        }
        drawCircle(FC.Magenta, 3.dp.toPx(), Offset(c.x + r * 0.22f, c.y - r * 0.2f))
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Reticle(Modifier.size(120.dp), active = false)
        Spacer(Modifier.height(18.dp))
        WordArt(title, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = FC.Muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(18.dp)); action() }
    }
}

/** Little round icon button with glow. */
@Composable
fun OrbButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = FC.Cyan, contentDescription: String? = null) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.45f), CircleShape)
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription, tint = color, modifier = Modifier.size(21.dp)) }
}
