package com.outbox.factcheck.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.outbox.factcheck.MainActivity
import com.outbox.factcheck.analysis.HitRenderer
import com.outbox.factcheck.analysis.Severity
import com.outbox.factcheck.data.MediaRecord
import com.outbox.factcheck.data.Status
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Backdrop
import com.outbox.factcheck.ui.components.Chip
import com.outbox.factcheck.ui.components.EmptyState
import com.outbox.factcheck.ui.components.Glass
import com.outbox.factcheck.ui.components.NeonButton
import com.outbox.factcheck.ui.components.OrbButton
import com.outbox.factcheck.ui.components.ScoreBadge
import com.outbox.factcheck.ui.components.WordArt
import com.outbox.factcheck.ui.theme.FC
import com.outbox.factcheck.work.ReviewActions
import java.io.File
import java.util.Date

private val TABS = listOf("Flagged", "Important", "Cleared", "Unreadable", "Ruled out")

/** Narrow the list by what was found. Codes come from Scoring. */
enum class MediaFilter(val label: String, val match: (MediaRecord) -> Boolean) {
    ALL("Everything", { true }),
    PHOTOS("Photos", { !it.isVideo }),
    VIDEOS("Videos", { it.isVideo }),
    FACES("Faces", { r -> r.has("face") }),
    CLOSE("Close contact", { r -> r.has("touching", "close", "near", "eyes_closed", "closeness", "tilt") }),
    FIGURES("Figures / bodies", { r -> r.has("body", "faceless", "silhouette", "silhouette_big") }),
    HIDDEN("Hidden / dark / far", { r -> r.has("dark_face", "small_face", "angled_face", "dark_scene", "faceless") }),
    MOVEMENT("Movement / lights", { r -> r.has("motion", "lights") }),
    SETTING("Bed / car / private", { r -> r.has("setting", "clothing") }),
    STRONG("Score 45+", { it.score >= 45 });
}

private fun MediaRecord.has(vararg codes: String) = reasons.any { it.code in codes }

fun reviewList(all: Collection<MediaRecord>, tab: Int, filter: MediaFilter, byScore: Boolean): List<MediaRecord> {
    val inTab = when (tab) {
        0 -> all.filter { it.status == Status.FLAGGED && !it.dismissed }
        1 -> all.filter { it.starred && !it.dismissed }
        2 -> all.filter { it.status == Status.CLEARED }
        3 -> all.filter { it.status == Status.ERROR }
        else -> all.filter { it.dismissed }
    }.filter(filter.match)
    return if (byScore) inTab.sortedWith(compareByDescending<MediaRecord> { it.starred }.thenByDescending { it.score }.thenByDescending { it.scannedAt })
    else inTab.sortedByDescending { it.takenAt ?: it.lastModified }
}

@Composable
fun ReviewScreen(vm: MainViewModel, nav: NavController, initialTab: Int = 0) {
    val records by vm.records.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, TABS.lastIndex)) }
    var byScore by rememberSaveable { mutableStateOf(true) }

    var filter by rememberSaveable { mutableIntStateOf(0) }
    val list = remember(records, tab, byScore, filter) { reviewList(records.values, tab, MediaFilter.values()[filter], byScore) }
    val tabCount = remember(records, tab) { reviewList(records.values, tab, MediaFilter.ALL, byScore).size }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back")
                Spacer(Modifier.width(12.dp))
                WordArt("REVIEW", fontSize = 24.sp)
                Spacer(Modifier.weight(1f))
                Chip(if (byScore) "Most suspicious" else "Newest", FC.Violet, Modifier.clickable { byScore = !byScore })
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TABS.forEachIndexed { i, t ->
                    val sel = i == tab
                    Text(
                        t,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (sel) FC.Void else FC.Text,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) FC.Cyan else Color(0x22FFFFFF)).clickable { tab = i }.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MediaFilter.values().forEachIndexed { i, f ->
                    val sel = i == filter
                    Chip(f.label, if (sel) FC.Magenta else FC.Muted, Modifier.clip(RoundedCornerShape(50)).clickable { filter = i })
                }
            }
            Spacer(Modifier.height(10.dp))
            if (list.isNotEmpty() && tab != 3) {
                NeonButton(
                    "Go through ${list.size} one by one",
                    { nav.navigate("triage?tab=$tab&filter=$filter&sort=$byScore") },
                    icon = Icons.Rounded.PlayCircle,
                    color = FC.Magenta,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                )
                Spacer(Modifier.height(10.dp))
            }
            if (list.isEmpty()) {
                if (tabCount > 0) {
                    EmptyState("NO MATCHES", "None of the $tabCount files here match \"${MediaFilter.values()[filter].label}\". Try another filter.")
                } else

                EmptyState(
                    title = when (tab) { 0 -> "NOTHING YET"; 1 -> "NONE MARKED"; 2 -> "NONE CLEARED"; 3 -> "ALL READABLE"; else -> "NONE RULED OUT" },
                    body = when (tab) {
                        0 -> "Run a scan. Anything that could be something lands here."
                        1 -> "Tap the star on a file you want to keep front and center."
                        2 -> "Files with zero signals after every pass show up here."
                        3 -> "Files the phone couldn't open will be listed here."
                        else -> "Files you looked at and said \"not it\"."
                    }
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    item(span = { GridItemSpan(2) }) {
                        Text("${list.size} file${if (list.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                    }
                    items(list, key = { it.id }) { r -> RecordCard(r) { nav.navigate("detail/${MainActivity.enc(r.id)}") } }
                }
            }
        }
    }
}

@Composable
private fun RecordCard(r: MediaRecord, onClick: () -> Unit) {
    val accent = if (r.starred) FC.Amber else FC.scoreColor(r.score)
    Column(
        Modifier.clip(RoundedCornerShape(18.dp)).background(FC.Ink).border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp)).clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)) {
            val img = r.hits.firstOrNull()?.imagePath?.let { File(it) }?.takeIf { it.exists() }
            AsyncImage(model = img ?: ReviewActions.uriOf(r), contentDescription = r.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xDD05060B)))))
            ScoreBadge(r.score, Modifier.align(Alignment.TopEnd).padding(8.dp), diameter = 40.dp)
            if (r.starred) Icon(Icons.Rounded.Star, null, tint = FC.Amber, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(22.dp))
            if (r.isVideo) {
                Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Videocam, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    val t = r.hits.firstOrNull()?.timeMs
                    Text(if (t != null) "@ ${HitRenderer.formatTime(t)}" else HitRenderer.formatTime(r.durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
            if (r.inReview) Icon(Icons.Rounded.Inventory2, "In Review folder", tint = FC.Cyan, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(16.dp))
        }
        Column(Modifier.padding(10.dp)) {
            Text(r.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                r.error ?: r.reasons.firstOrNull()?.text ?: "No signals",
                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (r.error != null) FC.Red else FC.Muted
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(vm: MainViewModel, nav: NavController, id: String) {
    val records by vm.records.collectAsStateWithLifecycle()
    val r = records[id] ?: records.values.firstOrNull { it.id == id }
    val ctx = LocalContext.current
    var confirmRestore by remember { mutableStateOf(false) }

    Backdrop {
        if (r == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, Modifier.padding(14.dp))
                EmptyState("GONE", "This record was cleared or moved. Check the Review list.")
            }
            return@Backdrop
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back")
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(statusLine(r), style = MaterialTheme.typography.bodySmall)
                }
                OrbButton(if (r.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, { vm.star(r) }, color = FC.Amber, contentDescription = "Mark important")
            }

            // Hit frames
            val hits = r.hits.filter { File(it.imagePath).exists() }
            if (hits.isNotEmpty()) {
                val pager = rememberPagerState { hits.size }
                HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 14.dp), pageSpacing = 10.dp) { i ->
                    val h = hits[i]
                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black).clickable { nav.navigate("viewer/${MainActivity.enc(r.id)}?t=${h.timeMs ?: 0}") }) {
                        AsyncImage(File(h.imagePath), null, Modifier.fillMaxWidth().aspectRatio(4f / 3f), contentScale = ContentScale.Fit)
                        Row(Modifier.fillMaxWidth().background(FC.Ink).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ScoreBadge(h.score, diameter = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (h.timeMs != null) "At ${HitRenderer.formatTime(h.timeMs)} · ${i + 1} of ${hits.size}" else "Moment ${i + 1} of ${hits.size}", style = MaterialTheme.typography.labelMedium, color = FC.Cyan)
                                Text(h.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                            Icon(if (r.isVideo) Icons.Rounded.PlayCircle else Icons.Rounded.Search, null, tint = FC.Cyan)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    repeat(hits.size) { i ->
                        Box(Modifier.padding(3.dp).size(if (pager.currentPage == i) 8.dp else 6.dp).clip(CircleShape).background(if (pager.currentPage == i) FC.Cyan else FC.Muted.copy(alpha = 0.4f)))
                    }
                }
            }

            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NeonButton(
                    if (r.isVideo) "Open forensic player" else "Open forensic viewer",
                    { nav.navigate("viewer/${MainActivity.enc(r.id)}?t=${hits.firstOrNull()?.timeMs ?: 0}") },
                    icon = Icons.Rounded.Search, modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!r.dismissed) {
                        NeonButton("Not it", { confirmRestore = true }, icon = Icons.AutoMirrored.Rounded.Undo, filled = false, color = FC.Lime, modifier = Modifier.weight(1f))
                    }
                    if (!r.inReview && r.status != Status.ERROR) {
                        NeonButton("To Review", { vm.sendToReview(r) }, icon = Icons.Rounded.Inventory2, filled = false, color = FC.Magenta, modifier = Modifier.weight(1f))
                    }
                    NeonButton("Open in…", {
                        val i = Intent(Intent.ACTION_VIEW).setDataAndType(ReviewActions.uriOf(r), r.mime.ifBlank { if (r.isVideo) "video/*" else "image/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try { ctx.startActivity(Intent.createChooser(i, "Open with")) } catch (_: ActivityNotFoundException) {}
                    }, icon = Icons.AutoMirrored.Rounded.OpenInNew, filled = false, color = FC.Violet, modifier = Modifier.weight(1f))
                }

                Glass(Modifier.fillMaxWidth(), accent = FC.Magenta) {
                    WordArt("WHY", fontSize = 15.sp, colors = listOf(FC.Magenta, Color.White, FC.Magenta))
                    Spacer(Modifier.height(8.dp))
                    if (r.reasons.isEmpty()) Text(r.error ?: "No signals in any pass.", style = MaterialTheme.typography.bodyMedium, color = FC.Muted)
                    r.reasons.forEach { reason ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            val c = when (reason.severity) { Severity.STRONG -> FC.Magenta; Severity.MEDIUM -> FC.Amber; Severity.WEAK -> FC.Cyan }
                            Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                            Spacer(Modifier.width(10.dp))
                            Text(reason.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            reason.timeMs?.let { t ->
                                Chip(HitRenderer.formatTime(t), FC.Cyan, Modifier.clickable { nav.navigate("viewer/${MainActivity.enc(r.id)}?t=$t") })
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("+${reason.points}", style = MaterialTheme.typography.labelMedium, color = c)
                        }
                    }
                }

                Glass(Modifier.fillMaxWidth()) {
                    WordArt("DETAILS", fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    Meta("Taken", r.takenAt?.let { DateFormat.format("EEE MMM d, yyyy · h:mm:ss a", Date(it)).toString() } ?: "No date in file")
                    Meta("Modified", DateFormat.format("EEE MMM d, yyyy · h:mm a", Date(r.lastModified)).toString())
                    r.location?.let { Meta("Location", it) }
                    r.device?.let { Meta("Camera", it) }
                    Meta("Size", Formatter.formatFileSize(ctx, r.size))
                    if (r.isVideo) Meta("Length", HitRenderer.formatTime(r.durationMs))
                    Meta("Examined", "${r.framesExamined} frame${if (r.framesExamined == 1) "" else "s"} at ${r.sensitivity}")
                    Meta("Location now", if (r.inReview) "Review folder (hidden from gallery)" else "Original folder")
                    r.sha256?.let { Meta("SHA-256", it, mono = true) }
                    if (r.passes.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Passes", style = MaterialTheme.typography.labelMedium, color = FC.Muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            r.passes.forEach { Chip(it, FC.Violet) }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        if (confirmRestore) {
            AlertDialog(
                onDismissRequest = { confirmRestore = false },
                containerColor = FC.Panel,
                title = { WordArt("RULE IT OUT?", fontSize = 18.sp) },
                text = {
                    Text(
                        if (r.inReview) "It'll be moved back to its original folder (checksum-verified) and won't be flagged again."
                        else "It'll be marked as ruled out and won't be flagged again.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = { TextButton({ confirmRestore = false; vm.restore(r); nav.popBackStack() }) { Text("Not it", color = FC.Lime) } },
                dismissButton = { TextButton({ confirmRestore = false }) { Text("Keep looking", color = FC.Muted) } }
            )
        }
    }
}

private fun statusLine(r: MediaRecord) = when {
    r.status == Status.ERROR -> "Couldn't be read"
    r.dismissed -> "Ruled out"
    r.status == Status.FLAGGED && r.inReview -> "Flagged · score ${r.score} · in Review"
    r.status == Status.FLAGGED -> "Flagged · score ${r.score}"
    else -> "Cleared · score ${r.score}"
}

@Composable
private fun Meta(label: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(104.dp))
        Text(value, style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = FC.Text) else MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
