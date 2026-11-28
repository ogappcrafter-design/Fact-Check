package com.outbox.factcheck.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.outbox.factcheck.ScanState
import com.outbox.factcheck.analysis.Sensitivity
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Backdrop
import com.outbox.factcheck.ui.components.Glass
import com.outbox.factcheck.ui.components.NeonButton
import com.outbox.factcheck.ui.components.OrbButton
import com.outbox.factcheck.ui.components.Reticle
import com.outbox.factcheck.ui.components.WordArt
import com.outbox.factcheck.ui.theme.Display
import com.outbox.factcheck.ui.theme.FC

@Composable
fun HomeScreen(vm: MainViewModel, nav: NavController) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::addFolder) }
    val counts by vm.folderCounts.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.pickFolder.collect { folderLauncher.launch(null) } }
    androidx.compose.runtime.LaunchedEffect(scan.running) { if (!scan.running) vm.refreshFolders() }

    Backdrop(intensity = if (scan.running) 1.5f else 1f) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                WordArt("FACT CHECK", fontSize = 24.sp)
                Spacer(Modifier.weight(1f))
                OrbButton(Icons.Rounded.History, { nav.navigate("log") }, contentDescription = "Evidence log")
                Spacer(Modifier.width(8.dp))
                OrbButton(Icons.Rounded.Settings, { nav.navigate("settings") }, color = FC.Magenta, contentDescription = "Settings")
            }

            AlertsOffBanner()

            ScanHero(scan, hasFolders = prefs.folders.isNotEmpty(), onStart = { vm.startScan(false) }, onRescan = { vm.startScan(true) }, onStop = vm::stopScan)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("FLAGGED", stats.flagged, FC.Magenta, Modifier.weight(1f)) { nav.navigate("review") }
                StatTile("IMPORTANT", stats.important, FC.Amber, Modifier.weight(1f)) { nav.navigate("review?tab=1") }
                StatTile("CLEARED", stats.cleared, FC.Lime, Modifier.weight(1f)) { nav.navigate("review?tab=2") }
            }
            if (stats.reviewBytes > 0 || stats.errors > 0) {
                Text(
                    buildString {
                        if (stats.reviewBytes > 0) append("${Formatter.formatShortFileSize(ctx, stats.reviewBytes)} set aside in Review")
                        if (stats.errors > 0) { if (isNotEmpty()) append("  ·  "); append("${stats.errors} couldn't be read") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }

            Glass(Modifier.fillMaxWidth()) {
                WordArt("FOLDERS", fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                if (prefs.folders.isEmpty()) {
                    Text("No folders yet. Add the ones holding the photos and videos you took.", style = MaterialTheme.typography.bodyMedium, color = FC.Muted)
                }
                prefs.folders.forEach { f ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Folder, null, tint = FC.Cyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(vm.folderLabel(f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val n = counts[f]
                            Text(
                                when {
                                    n == null -> "Counting…"
                                    n < 0 -> "No access. Remove it and add it again."
                                    n == 0 -> "No photos or videos in here. Pick a different folder."
                                    else -> "%,d photos & videos".format(n)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when { n == null -> FC.Muted; n <= 0 -> FC.Red; else -> FC.Lime }
                            )
                        }
                        Icon(Icons.Rounded.Close, "Remove", tint = FC.Muted, modifier = Modifier.size(20.dp).clickable { vm.removeFolder(f) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                NeonButton("Add folder", { folderLauncher.launch(null) }, icon = Icons.Rounded.Add, filled = false)
            }

            Glass(Modifier.fillMaxWidth(), accent = FC.Magenta) {
                WordArt("SENSITIVITY", fontSize = 15.sp, colors = listOf(FC.Magenta, Color.White, FC.Amber, FC.Magenta))
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0x33000000)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Sensitivity.values().forEach { s ->
                        val sel = s == prefs.sensitivity
                        val c = when (s) { Sensitivity.PARANOID -> FC.Magenta; Sensitivity.SUSPICIOUS -> FC.Amber; Sensitivity.CAREFUL -> FC.Cyan; Sensitivity.RELAXED -> FC.Lime }
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                                .background(if (sel) c.copy(alpha = 0.22f) else Color.Transparent)
                                .border(1.dp, if (sel) c else Color.Transparent, RoundedCornerShape(11.dp))
                                .clickable { vm.setSensitivity(s) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(s.label, style = MaterialTheme.typography.labelMedium, color = if (sel) c else FC.Muted, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                AnimatedContent(prefs.sensitivity, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "blurb") { s ->
                    Text(s.blurb, style = MaterialTheme.typography.bodyMedium, color = FC.Text.copy(alpha = 0.8f))
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Deep video", style = MaterialTheme.typography.titleSmall)
                        Text("Watches the in-between frames too. Slower, misses less. Always on in Paranoid.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        prefs.deepVideo || prefs.sensitivity == Sensitivity.PARANOID,
                        onCheckedChange = { v -> vm.edit { it.copy(deepVideo = v) } },
                        enabled = prefs.sensitivity != Sensitivity.PARANOID,
                        colors = SwitchDefaults.colors(checkedTrackColor = FC.Magenta, checkedThumbColor = Color.White)
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ScanHero(scan: ScanState, hasFolders: Boolean, onStart: () -> Unit, onRescan: () -> Unit, onStop: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), accent = if (scan.running) FC.Magenta else FC.Cyan, padding = 16.dp) {
        AnimatedContent(scan.running, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }, label = "hero") { running ->
            if (running) LiveScan(scan, onStop) else Idle(scan, hasFolders, onStart, onRescan)
        }
    }
}

@Composable
private fun Idle(scan: ScanState, hasFolders: Boolean, onStart: () -> Unit, onRescan: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Reticle(Modifier.size(150.dp), active = false)
        Spacer(Modifier.height(12.dp))
        val problem = scan.lastSummary.startsWith("No ") || scan.lastSummary.startsWith("Lost") || scan.lastSummary.startsWith("Scan hit") || scan.lastSummary.startsWith("All ")
        Text(
            when {
                !hasFolders -> "Pick the folder that has your photos and videos."
                scan.lastSummary.isNotBlank() -> if (problem) scan.lastSummary else "Last scan: ${scan.lastSummary}"
                else -> "Ready when you are."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (problem) FC.Amber else FC.Muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        NeonButton(if (hasFolders) "Start scan" else "Pick a folder to start", onStart, icon = Icons.Rounded.PlayArrow, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        NeonButton("Re-check everything", onRescan, icon = Icons.Rounded.Refresh, filled = false, enabled = hasFolders, color = FC.Violet, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun LiveScan(scan: ScanState, onStop: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "live")
    val beam by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "beam")
    val overall by animateFloatAsState(if (scan.total == 0) 0f else ((scan.index - 1).coerceAtLeast(0) + scan.fileFraction) / scan.total, tween(400), label = "o")
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
            val p = scan.preview
            if (p != null && !p.isRecycled) {
                Image(p.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Reticle(Modifier.size(110.dp).align(Alignment.Center))
            }
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height * beam
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, FC.Cyan.copy(alpha = 0.35f), Color.Transparent), startY = y - 60f, endY = y + 8f))
                drawLine(FC.Cyan, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
                val l = size.minDimension * 0.12f
                val c = FC.Magenta
                val sw = 5f
                drawLine(c, Offset(12f, 12f), Offset(12f + l, 12f), sw, StrokeCap.Round); drawLine(c, Offset(12f, 12f), Offset(12f, 12f + l), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - 12f, 12f), Offset(size.width - 12f - l, 12f), sw, StrokeCap.Round); drawLine(c, Offset(size.width - 12f, 12f), Offset(size.width - 12f, 12f + l), sw, StrokeCap.Round)
                drawLine(c, Offset(12f, size.height - 12f), Offset(12f + l, size.height - 12f), sw, StrokeCap.Round); drawLine(c, Offset(12f, size.height - 12f), Offset(12f, size.height - 12f - l), sw, StrokeCap.Round)
                drawLine(c, Offset(size.width - 12f, size.height - 12f), Offset(size.width - 12f - l, size.height - 12f), sw, StrokeCap.Round); drawLine(c, Offset(size.width - 12f, size.height - 12f), Offset(size.width - 12f, size.height - 12f - l), sw, StrokeCap.Round)
            }
            Text(
                scan.currentPass.ifBlank { scan.phase }.uppercase(),
                fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.4.sp, color = FC.Cyan,
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp).background(Color(0xAA05060B), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(scan.currentName.ifBlank { scan.phase }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { scan.fileFraction }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)), color = FC.Magenta, trackColor = FC.Magenta.copy(alpha = 0.15f))
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(progress = { overall }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)), color = FC.Cyan, trackColor = FC.Cyan.copy(alpha = 0.15f))
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (scan.total > 0) "File ${scan.index} of ${scan.total}" else scan.phase, style = MaterialTheme.typography.bodySmall)
                Text("${scan.flagged} flagged · ${scan.cleared} cleared" + if (scan.errors > 0) " · ${scan.errors} unreadable" else "", style = MaterialTheme.typography.labelMedium, color = if (scan.flagged > 0) FC.Magenta else FC.Text)
            }
            NeonButton("Stop", onStop, icon = Icons.Rounded.Stop, filled = false, color = FC.Red)
        }
        Text("Keeps going with the screen off.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun StatTile(label: String, value: Int, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Glass(modifier, accent = color, padding = 14.dp, onClick = onClick) {
        Text("$value", fontFamily = Display, fontWeight = FontWeight.Black, fontSize = 26.sp, color = color)
        Text(label, fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 1.2.sp, color = FC.Muted)
    }
}

@Composable
private fun AlertsOffBanner() {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val ctx = LocalContext.current
    var granted by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    if (granted) return
    Glass(Modifier.fillMaxWidth(), accent = FC.Amber, padding = 14.dp, onClick = { launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Settings, null, tint = FC.Amber, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Alerts are off", style = MaterialTheme.typography.titleSmall, color = FC.Amber)
                Text("You won't get pinged when something's flagged. Tap to turn them on.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
