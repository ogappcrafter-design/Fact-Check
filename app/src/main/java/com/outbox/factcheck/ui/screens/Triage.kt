package com.outbox.factcheck.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.outbox.factcheck.MainActivity
import com.outbox.factcheck.analysis.HitRenderer
import com.outbox.factcheck.analysis.Severity
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Backdrop
import com.outbox.factcheck.ui.components.Chip
import com.outbox.factcheck.ui.components.EmptyState
import com.outbox.factcheck.ui.components.NeonButton
import com.outbox.factcheck.ui.components.OrbButton
import com.outbox.factcheck.ui.components.ScoreBadge
import com.outbox.factcheck.ui.components.WordArt
import com.outbox.factcheck.ui.theme.FC
import com.outbox.factcheck.work.ReviewActions
import java.io.File

/** One flagged file at a time: look, decide, next. */
@Composable
fun TriageScreen(vm: MainViewModel, nav: NavController, tab: Int, filterIndex: Int, byScore: Boolean) {
    val records by vm.records.collectAsStateWithLifecycle()
    // Snapshot the queue on entry so decisions don't reshuffle it under your thumb.
    val queue = rememberSaveable {
        reviewList(records.values, tab, MediaFilter.values().getOrElse(filterIndex) { MediaFilter.ALL }, byScore).map { it.id }.toTypedArray()
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var ruledOut by rememberSaveable { mutableIntStateOf(0) }
    var marked by rememberSaveable { mutableIntStateOf(0) }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back to list")
                Spacer(Modifier.width(12.dp))
                WordArt(if (index < queue.size) "${index + 1} / ${queue.size}" else "DONE", fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                if (index > 0 && index <= queue.size) Chip("Previous", FC.Violet, Modifier.clip(RoundedCornerShape(50)).clickable { index-- })
            }
            LinearProgressIndicator(
                progress = { if (queue.isEmpty()) 1f else index.toFloat() / queue.size },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(4.dp).clip(RoundedCornerShape(50)),
                color = FC.Magenta, trackColor = FC.Magenta.copy(alpha = 0.15f)
            )
            Spacer(Modifier.height(10.dp))

            if (index >= queue.size) {
                EmptyState(
                    "ALL CAUGHT UP",
                    "You went through ${queue.size}. Ruled out $ruledOut, marked $marked important. Everything else is still in Review.",
                    action = { NeonButton("Back to Review", { nav.popBackStack() }) }
                )
                return@Column
            }

            // A file ruled out a moment ago gets a new id; fall back to the same file by name so the card doesn't vanish mid-animation.
            val r = records[queue[index]]
            if (r == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("That one was already handled.", style = MaterialTheme.typography.bodyMedium, color = FC.Muted)
                }
                Row(Modifier.fillMaxWidth().padding(14.dp)) { NeonButton("Next", { index++ }, icon = Icons.AutoMirrored.Rounded.ArrowForward, modifier = Modifier.fillMaxWidth()) }
                return@Column
            }

            AnimatedContent(
                targetState = r.id,
                transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
                modifier = Modifier.weight(1f),
                label = "card"
            ) { id ->
                val rec = records[id] ?: r
                val hits = rec.hits.filter { File(it.imagePath).exists() }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
                        if (hits.isNotEmpty()) {
                            val pager = rememberPagerState { hits.size }
                            HorizontalPager(pager, Modifier.fillMaxSize(), contentPadding = PaddingValues(0.dp)) { i ->
                                AsyncImage(
                                    File(hits[i].imagePath), null,
                                    Modifier.fillMaxSize().clickable { nav.navigate("viewer/${MainActivity.enc(rec.id)}?t=${hits[i].timeMs ?: 0}") },
                                    contentScale = ContentScale.Fit
                                )
                            }
                            if (hits.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(8.dp)) {
                                repeat(hits.size) { i ->
                                    Box(Modifier.padding(3.dp).size(if (pager.currentPage == i) 8.dp else 6.dp).clip(CircleShape).background(if (pager.currentPage == i) FC.Cyan else Color.White.copy(alpha = 0.4f)))
                                }
                            }
                            val t = hits.getOrNull(pager.currentPage)?.timeMs
                            if (t != null) Chip("@ ${HitRenderer.formatTime(t)}", FC.Cyan, Modifier.align(Alignment.TopStart).padding(10.dp))
                        } else {
                            AsyncImage(
                                ReviewActions.uriOf(rec), null,
                                Modifier.fillMaxSize().clickable { nav.navigate("viewer/${MainActivity.enc(rec.id)}?t=0") },
                                contentScale = ContentScale.Fit
                            )
                        }
                        Icon(Icons.Rounded.Search, "Open in forensic viewer", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(22.dp))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ScoreBadge(rec.score, diameter = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rec.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            rec.reasons.take(3).forEach { reason ->
                                val c = when (reason.severity) { Severity.STRONG -> FC.Magenta; Severity.MEDIUM -> FC.Amber; Severity.WEAK -> FC.Cyan }
                                Text("• ${reason.text}" + (reason.timeMs?.let { " @ ${HitRenderer.formatTime(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonButton("Not it", {
                    vm.restore(r); ruledOut++; index++
                }, icon = Icons.AutoMirrored.Rounded.Undo, filled = false, color = FC.Lime, modifier = Modifier.weight(1f))
                NeonButton(if (r.starred) "Unmark" else "Important", {
                    if (!r.starred) marked++ else marked = (marked - 1).coerceAtLeast(0)
                    vm.star(r)
                    if (!r.starred) index++
                }, icon = if (r.starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, filled = false, color = FC.Amber, modifier = Modifier.weight(1f))
            }
            NeonButton(
                "Keep in Review · next",
                { index++ },
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                color = FC.Cyan,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            )
            Text(
                "Tap the picture for the forensic viewer (zoom, filters, slow-mo). Swipe the picture to see every flagged moment.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
        }
    }
}
