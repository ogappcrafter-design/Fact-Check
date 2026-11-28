package com.outbox.factcheck.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Backdrop
import com.outbox.factcheck.ui.components.Chip
import com.outbox.factcheck.ui.components.Glass
import com.outbox.factcheck.ui.components.NeonButton
import com.outbox.factcheck.ui.components.Reticle
import com.outbox.factcheck.ui.components.ScoreBadge
import com.outbox.factcheck.ui.components.WordArt
import com.outbox.factcheck.ui.theme.FC
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun IntroScreen(onDone: () -> Unit) {
    var finished by remember { mutableStateOf(false) }
    val done = { if (!finished) { finished = true; onDone() } }
    val lens = remember { Animatable(0.4f) }
    val tagAlpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { lens.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 120f)) }
        delay(1700)
        tagAlpha.animateTo(1f, tween(700))
        delay(1300)
        done()
    }
    Backdrop(Modifier.clickable(remember { MutableInteractionSource() }, null) { done() }, intensity = 1.4f) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Reticle(Modifier.size(190.dp).scale(lens.value).alpha(lens.value.coerceIn(0f, 1f)))
            Spacer(Modifier.height(34.dp))
            WordArt("FACT", fontSize = 58.sp, reveal = true, revealDelayMs = 250)
            WordArt("CHECK", fontSize = 58.sp, reveal = true, revealDelayMs = 650, colors = listOf(FC.Magenta, Color.White, FC.Cyan, FC.Violet, FC.Magenta))
            Spacer(Modifier.height(20.dp))
            Text(
                "Every frame. Every shadow. Twice.",
                style = MaterialTheme.typography.bodyLarge,
                color = FC.Muted,
                modifier = Modifier.alpha(tagAlpha.value)
            )
        }
        Text(
            "tap to skip",
            style = MaterialTheme.typography.labelSmall,
            color = FC.Muted.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp)
        )
    }
}

private data class Page(val title: String, val body: String)

@Composable
fun OnboardingScreen(vm: MainViewModel, onDone: () -> Unit) {
    val pages = listOf(
        Page("POINT IT", "Pick the folders with your photos and videos. Fact Check only reads what you pick, and nothing ever leaves this phone. It doesn't even have internet permission."),
        Page("IT LOOKS HARDER", "Every photo is checked as up to 30 versions: brightened, night-boosted, sharpened, rotated, and zoomed into tiles. Every video gets watched four times at different speeds, then frame by frame around anything at all."),
        Page("YOU DECIDE", "If it could be something, it's flagged and moved to a hidden Review folder after a checksum proves the copy is perfect. Flagged means look, not proof. You make the call."),
        Page("SET UP", "")
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var notifAsked by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifAsked = true }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::addFolder) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                        when (i) {
                            0 -> FolderArt()
                            1 -> PassesArt()
                            2 -> VerdictArt()
                            else -> Reticle(Modifier.size(170.dp))
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    WordArt(pages[i].title, fontSize = 30.sp, reveal = pager.currentPage == i)
                    Spacer(Modifier.height(14.dp))
                    if (i < 3) {
                        Text(pages[i].body, style = MaterialTheme.typography.bodyLarge, color = FC.Text.copy(alpha = 0.85f), textAlign = TextAlign.Center)
                    } else {
                        SetupStep(
                            done = notifAsked || Build.VERSION.SDK_INT < 33,
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Allow alerts",
                            body = "So it can ping you the second something's found."
                        ) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        Spacer(Modifier.height(12.dp))
                        SetupStep(
                            done = prefs.folders.isNotEmpty(),
                            icon = Icons.Rounded.CreateNewFolder,
                            title = if (prefs.folders.isEmpty()) "Pick a folder" else "${prefs.folders.size} folder${if (prefs.folders.size > 1) "s" else ""} added · add more",
                            body = "Camera, Screenshots, Downloads… wherever the files are."
                        ) { folderLauncher.launch(null) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(pages.size) { i ->
                        val active = pager.currentPage == i
                        Box(Modifier.height(8.dp).width(if (active) 26.dp else 8.dp).clip(CircleShape).background(if (active) FC.Cyan else FC.Muted.copy(alpha = 0.4f)))
                    }
                }
                Spacer(Modifier.weight(1f))
                val last = pager.currentPage == pages.lastIndex
                NeonButton(
                    if (last) "Let's go" else "Next",
                    onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    icon = if (last) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.ArrowForward
                )
            }
        }
    }
}

@Composable
private fun SetupStep(done: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String, onClick: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), accent = if (done) FC.Lime else FC.Cyan, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (done) Icons.Rounded.CheckCircle else icon, null, tint = if (done) FC.Lime else FC.Cyan, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun FolderArt() {
    val inf = rememberInfiniteTransition(label = "folder")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "t")
    Canvas(Modifier.size(220.dp)) {
        val cardW = size.width * 0.46f; val cardH = cardW * 0.75f
        for (i in 0 until 5) {
            val p = (t + i / 5f) % 1f
            val x = size.width * 0.5f - cardW / 2 + (i - 2) * 18f
            val y = size.height * (0.85f - p * 0.7f)
            val a = (1f - kotlin.math.abs(p - 0.5f) * 2f).coerceIn(0f, 1f)
            drawRoundRect(Brush.linearGradient(listOf(FC.Cyan.copy(alpha = 0.25f * a), FC.Violet.copy(alpha = 0.35f * a))), Offset(x, y - cardH / 2), Size(cardW, cardH), androidx.compose.ui.geometry.CornerRadius(16f))
            drawRoundRect(FC.Cyan.copy(alpha = 0.8f * a), Offset(x, y - cardH / 2), Size(cardW, cardH), androidx.compose.ui.geometry.CornerRadius(16f), style = Stroke(2f))
            drawCircle(FC.Magenta.copy(alpha = a), 6f, Offset(x + cardW * 0.75f, y - cardH * 0.2f))
        }
        drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent)), Offset(size.width * 0.1f, size.height * 0.5f), Offset(size.width * 0.9f, size.height * 0.5f), strokeWidth = 3f)
    }
}

@Composable
private fun PassesArt() {
    val labels = listOf("Brightened", "Night boost", "Zoom 3×3", "Rotated", "Sharpened", "1 frame/sec", "Between frames", "5 frames/sec")
    var shown by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(260); shown = (shown + 1) % (labels.size + 4) } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEachIndexed { col, l ->
                    val idx = row * 2 + col
                    AnimatedVisibility(visible = idx < shown, enter = fadeIn() + slideInVertically { it / 2 }) {
                        Chip(l, if (idx % 3 == 0) FC.Magenta else if (idx % 3 == 1) FC.Cyan else FC.Amber)
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictArt() {
    val inf = rememberInfiniteTransition(label = "v")
    val pulse by inf.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "p")
    Glass(Modifier.width(210.dp).scale(pulse), accent = FC.Magenta) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreBadge(78, diameter = 52.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Check this one", style = MaterialTheme.typography.titleSmall)
                Text("Faces very close · 0:42.6", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
