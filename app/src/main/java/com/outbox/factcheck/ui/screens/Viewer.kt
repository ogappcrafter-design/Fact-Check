package com.outbox.factcheck.ui.screens

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.outbox.factcheck.analysis.HitRenderer
import com.outbox.factcheck.ui.MainViewModel
import com.outbox.factcheck.ui.components.Chip
import com.outbox.factcheck.ui.components.EmptyState
import com.outbox.factcheck.ui.components.OrbButton
import com.outbox.factcheck.ui.theme.FC
import com.outbox.factcheck.work.ReviewActions
import kotlinx.coroutines.delay

/** Look filters — the same tricks the scanner used, so you can see what it saw. */
enum class Look(val label: String, val matrix: FloatArray?) {
    NORMAL("Normal", null),
    BRIGHT("Brighten", floatArrayOf(1.7f, 0f, 0f, 0f, 25f, 0f, 1.7f, 0f, 0f, 25f, 0f, 0f, 1.7f, 0f, 25f, 0f, 0f, 0f, 1f, 0f)),
    NIGHT("Night", floatArrayOf(3f, 0f, 0f, 0f, 35f, 0f, 3f, 0f, 0f, 35f, 0f, 0f, 3f, 0f, 35f, 0f, 0f, 0f, 1f, 0f)),
    CONTRAST("Contrast", floatArrayOf(1.9f, 0f, 0f, 0f, -115f, 0f, 1.9f, 0f, 0f, -115f, 0f, 0f, 1.9f, 0f, -115f, 0f, 0f, 0f, 1f, 0f)),
    GRAY("Gray", floatArrayOf(0.3f, 0.59f, 0.11f, 0f, 0f, 0.3f, 0.59f, 0.11f, 0f, 0f, 0.3f, 0.59f, 0.11f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
    SHADOWS("Shadows", floatArrayOf(2.2f, 0f, 0f, 0f, 60f, 0f, 2.2f, 0f, 0f, 60f, 0f, 0f, 2.2f, 0f, 60f, 0f, 0f, 0f, 1f, 0f)),
    INVERT("Invert", floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f));
}

@Composable
fun ViewerScreen(vm: MainViewModel, nav: NavController, id: String, startMs: Long) {
    val records by vm.records.collectAsStateWithLifecycle()
    val r = records[id]
    var look by remember { mutableStateOf(Look.NORMAL) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (r == null) {
            EmptyState("GONE", "This file isn't on record anymore.")
            return@Box
        }
        val uri = remember(r.reviewDocId, r.docId) { ReviewActions.uriOf(r) }
        val zoomMod = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 10f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = if (scale > 1f) 1f else 3f; if (scale == 1f) offset = Offset.Zero }) }

        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OrbButton(Icons.AutoMirrored.Rounded.ArrowBack, { nav.popBackStack() }, contentDescription = "Back")
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text("Pinch to zoom ×${"%.1f".format(scale)} · double-tap", style = MaterialTheme.typography.bodySmall)
                }
                if (scale > 1f) OrbButton(Icons.Rounded.ZoomOutMap, { scale = 1f; offset = Offset.Zero }, color = FC.Amber, contentDescription = "Reset zoom")
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (r.isVideo) {
                    VideoPane(uri, startMs, look, r.reasons.mapNotNull { it.timeMs } + r.hits.mapNotNull { it.timeMs }, zoomMod, scale, offset)
                } else {
                    val ctx = LocalContext.current
                    Box(zoomMod, contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = ImageRequest.Builder(ctx).data(uri).size(4096).build(),
                            contentDescription = r.name,
                            contentScale = ContentScale.Fit,
                            colorFilter = look.matrix?.let { ColorFilter.colorMatrix(ColorMatrix(it)) },
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp).navigationBarsPadding(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Look.values().forEach { l ->
                    Chip(l.label, if (l == look) FC.Magenta else FC.Cyan, Modifier.clip(RoundedCornerShape(50)).clickable { look = l })
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPane(
    uri: android.net.Uri,
    startMs: Long,
    look: Look,
    marks: List<Long>,
    zoomMod: Modifier,
    scale: Float,
    offset: Offset
) {
    val ctx = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            setSeekParameters(SeekParameters.EXACT)
            prepare()
            seekTo(startMs)
            playWhenReady = false
        }
    }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(startMs) }
    var dur by remember { mutableLongStateOf(0L) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var textureView by remember { mutableStateOf<TextureView?>(null) }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val rotated = videoSize.unappliedRotationDegrees == 90 || videoSize.unappliedRotationDegrees == 270
                    val w = videoSize.width * videoSize.pixelWidthHeightRatio
                    aspect = if (rotated) videoSize.height / w else w / videoSize.height
                }
            }
            override fun onPlaybackStateChanged(state: Int) { if (player.duration > 0) dur = player.duration }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    LaunchedEffect(player) { while (true) { pos = player.currentPosition; if (player.duration > 0) dur = player.duration; delay(60) } }
    LaunchedEffect(look, textureView) {
        val tv = textureView ?: return@LaunchedEffect
        if (look.matrix == null) tv.setLayerType(View.LAYER_TYPE_NONE, null)
        else tv.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(look.matrix) })
    }

    Column(Modifier.fillMaxSize()) {
        Box(zoomMod.weight(1f), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { c -> TextureView(c).also { tv -> player.setVideoTextureView(tv); textureView = tv } },
                modifier = Modifier.aspectRatio(aspect).graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
            )
        }
        Column(Modifier.fillMaxWidth().background(Color(0xE605060B)).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Slider(
                    value = if (dur > 0) pos.toFloat() / dur else 0f,
                    onValueChange = { if (dur > 0) player.seekTo((it * dur).toLong()) },
                    colors = SliderDefaults.colors(thumbColor = FC.Cyan, activeTrackColor = FC.Cyan, inactiveTrackColor = FC.Cyan.copy(alpha = 0.2f))
                )
                if (dur > 0) Canvas(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 10.dp)) {
                    marks.distinct().forEach { t ->
                        val x = size.width * (t.toFloat() / dur)
                        drawLine(FC.Magenta, Offset(x, size.height * 0.22f), Offset(x, size.height * 0.36f), strokeWidth = 4f)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${HitRenderer.formatTime(pos)} / ${HitRenderer.formatTime(dur)}", style = MaterialTheme.typography.labelMedium, color = FC.Cyan)
                Spacer(Modifier.weight(1f))
                listOf(0.1f, 0.25f, 0.5f, 1f, 2f).forEach { s ->
                    Text(
                        if (s < 1f) "${s}×".removePrefix("0") else "${s.toInt()}×",
                        fontSize = 12.sp,
                        color = if (s == speed) FC.Void else FC.Text,
                        modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(50)).background(if (s == speed) FC.Magenta else Color(0x22FFFFFF))
                            .clickable { speed = s; player.playbackParameters = PlaybackParameters(s) }.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val sorted = marks.distinct().sorted()
                OrbButton(Icons.Rounded.SkipPrevious, { sorted.lastOrNull { it < pos - 300 }?.let { player.seekTo(it) } }, color = FC.Magenta, contentDescription = "Previous flagged moment")
                OrbButton(Icons.Rounded.ChevronLeft, { player.pause(); player.seekTo((pos - 33).coerceAtLeast(0)) }, contentDescription = "Back one frame")
                OrbButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, { if (playing) player.pause() else player.play() }, color = FC.Lime, contentDescription = "Play/pause")
                OrbButton(Icons.Rounded.ChevronRight, { player.pause(); player.seekTo(pos + 33) }, contentDescription = "Forward one frame")
                OrbButton(Icons.Rounded.SkipNext, { sorted.firstOrNull { it > pos + 300 }?.let { player.seekTo(it) } }, color = FC.Magenta, contentDescription = "Next flagged moment")
            }
        }
    }
}
