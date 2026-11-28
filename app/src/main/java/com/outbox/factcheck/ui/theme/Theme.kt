package com.outbox.factcheck.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.outbox.factcheck.R

object FC {
    val Void = Color(0xFF05060B)
    val Ink = Color(0xFF0B0E1A)
    val Panel = Color(0xFF141933)
    val Line = Color(0x3338F2FF)
    val Cyan = Color(0xFF38F2FF)
    val Magenta = Color(0xFFFF3D9A)
    val Violet = Color(0xFF8B5CFF)
    val Amber = Color(0xFFFFC24B)
    val Lime = Color(0xFF7CFF6B)
    val Red = Color(0xFFFF4D5E)
    val Text = Color(0xFFE8FBFF)
    val Muted = Color(0xFF8A93B8)

    fun scoreColor(score: Int): Color = when {
        score >= 65 -> Magenta
        score >= 45 -> Amber
        score >= 22 -> Cyan
        score > 0 -> Violet
        else -> Lime
    }
}

@OptIn(ExperimentalTextApi::class)
val Display = FontFamily(
    Font(R.font.orbitron, FontWeight.Black, variationSettings = FontVariation.Settings(FontVariation.weight(900))),
    Font(R.font.orbitron, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.orbitron, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500)))
)

@OptIn(ExperimentalTextApi::class)
val Body = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

private val typography = Typography(
    bodyLarge = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 23.sp, color = FC.Text),
    bodyMedium = TextStyle(fontFamily = Body, fontSize = 14.sp, lineHeight = 20.sp, color = FC.Text),
    bodySmall = TextStyle(fontFamily = Body, fontSize = 12.sp, lineHeight = 16.sp, color = FC.Muted),
    titleMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = FC.Text),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = FC.Text),
    labelLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.6.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp)
)

@Composable
fun FactCheckTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = FC.Cyan, onPrimary = FC.Void,
            secondary = FC.Magenta, onSecondary = FC.Void,
            tertiary = FC.Amber,
            background = FC.Void, onBackground = FC.Text,
            surface = FC.Ink, onSurface = FC.Text,
            surfaceVariant = FC.Panel, onSurfaceVariant = FC.Muted,
            outline = FC.Line, error = FC.Red
        ),
        typography = typography,
        content = content
    )
}
