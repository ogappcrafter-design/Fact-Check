package com.outbox.factcheck.analysis

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.outbox.factcheck.data.Hit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * The forensic pipeline.
 *
 * Photos: every photo is examined as ~15–30 processed versions — brightened, night-boosted,
 * contrast-equalized, sharpened, grayscale, rotated three ways, and cut into overlapping
 * 2×2 and 3×3 zoom tiles (brightened tiles too). Faces, bodies, person silhouettes and scene
 * labels are looked for in each version and mapped back onto the original.
 *
 * Videos are watched four times at different speeds:
 *  1. Skim (1 frame/sec): full detector set + brightened + sideways.
 *  2. Sweep (the in-between half-seconds): fast face + silhouette check, so nothing that
 *     appears for under a second is skipped.
 *  3. Zoom (every few seconds): frames cut into 3×3 tiles for small/background people.
 *  4. Frame-step (5 frames/sec) around EVERY moment that showed any signal, any movement,
 *     or any lighting change — each of those frames gets the full photo battery.
 */
class MediaAnalyzer(
    private val context: Context,
    private val det: Detectors,
    private val hitsDir: File
) {
    data class Progress(val fraction: Float, val pass: String, val preview: Bitmap?)

    data class Output(
        val score: Int,
        val reasons: List<Reason>,
        val hits: List<Hit>,
        val framesExamined: Int,
        val passes: List<String>,
        val durationMs: Long,
        val takenAt: Long?,
        val location: String?,
        val device: String?
    )

    private class Kept(val obs: FrameObs, val score: Int, val reasons: List<Reason>, val bitmap: Bitmap)

    /** Keeps the K most suspicious frames, spread out in time. */
    private class TopFrames(private val k: Int) {
        val items = mutableListOf<Kept>()
        fun offer(obs: FrameObs, score: Int, reasons: List<Reason>, bitmap: () -> Bitmap) {
            if (score <= 0) return
            val t = obs.timeMs
            val near = if (t == null) null else items.firstOrNull { it.obs.timeMs != null && kotlin.math.abs(it.obs.timeMs - t) < 1500 }
            if (near != null) {
                if (score > near.score) { items.remove(near); near.bitmap.recycle(); items += Kept(obs, score, reasons, bitmap()) }
                return
            }
            if (items.size < k) { items += Kept(obs, score, reasons, bitmap()); return }
            val worst = items.minBy { it.score }
            if (score > worst.score) { items.remove(worst); worst.bitmap.recycle(); items += Kept(obs, score, reasons, bitmap()) }
        }
    }

    suspend fun analyze(
        uri: Uri,
        isVideo: Boolean,
        fileKey: String,
        level: Sensitivity,
        deep: Boolean,
        onProgress: (Progress) -> Unit
    ): Output = if (isVideo) analyzeVideo(uri, fileKey, level, deep, onProgress) else analyzePhoto(uri, fileKey, level, onProgress)

    // ---------------------------------------------------------------- photos

    private suspend fun analyzePhoto(uri: Uri, key: String, level: Sensitivity, onProgress: (Progress) -> Unit): Output {
        val cr = context.contentResolver
        val base = ImageOps.decode(cr, uri, 1600)
        val hi = runCatching { ImageOps.decode(cr, uri, 3200) }.getOrNull()?.takeIf { maxOf(it.width, it.height) > 1700 }
        onProgress(Progress(0.1f, "Full battery", ImageOps.scaleDown(base, 480)))
        val obs = examineStill(base, hi, level, null, "Full battery", allRotations = true, zoom = true)
        hi?.recycle()
        val result = Scoring.scoreFile(listOf(obs), labelThreshold = level.labelConfidence)
        val top = TopFrames(1)
        val (fs, fr) = Scoring.scoreFrame(obs, level.labelConfidence)
        top.offer(obs, fs, fr) { ImageOps.scaleDown(base, 1280).let { if (it === base) base.copy(Bitmap.Config.ARGB_8888, false) else it } }
        val hits = saveHits(top, key)
        base.recycle()
        val meta = photoMeta(uri)
        return Output(result.score, result.reasons, hits, 1, listOf("Full battery (${variantCountPhoto(level)} versions)"), 0, meta.first, meta.second, meta.third)
    }

    private fun variantCountPhoto(level: Sensitivity) = when (level) {
        Sensitivity.PARANOID -> 30
        Sensitivity.SUSPICIOUS -> 24
        else -> 16
    }

    /** Runs every detector on every processed version of one frame. */
    private suspend fun examineStill(
        base: Bitmap,
        hi: Bitmap?,
        level: Sensitivity,
        timeMs: Long?,
        pass: String,
        allRotations: Boolean,
        zoom: Boolean
    ): FrameObs {
        val full = level == Sensitivity.PARANOID || level == Sensitivity.SUSPICIOUS
        val paranoid = level == Sensitivity.PARANOID
        val luma = ImageOps.meanLuma(base)
        val made = mutableListOf<Bitmap>()
        fun keep(b: Bitmap) = b.also { made += it }

        val bright = keep(ImageOps.brighten(base, luma))
        val variants = mutableListOf(ImageOps.whole(Variant.ORIGINAL, base), ImageOps.whole(Variant.BRIGHTENED, bright))
        val equalized = if (full || luma < 0.4f) keep(ImageOps.equalize(base)) else null
        equalized?.let { variants += ImageOps.whole(Variant.EQUALIZED, it) }
        val night = if (luma < 0.35f || paranoid) keep(ImageOps.night(base)) else null
        night?.let { variants += ImageOps.whole(Variant.NIGHT, it) }
        if (full) {
            variants += ImageOps.whole(Variant.SHARPENED, keep(ImageOps.sharpen(base)))
            variants += ImageOps.whole(Variant.GRAYSCALE, keep(ImageOps.grayscale(base)))
        }
        val rotations = buildList {
            add(90 to Variant.ROTATED_90); add(270 to Variant.ROTATED_270)
            if (allRotations && paranoid) add(180 to Variant.ROTATED_180)
        }
        val rotated = rotations.map { (deg, v) ->
            val rb = keep(ImageOps.rotate(base, deg))
            VariantImage(v, rb) { ImageOps.unrotate(it, deg) }
        }
        variants += rotated
        if (zoom) {
            val src = hi ?: base
            variants += ImageOps.tiles(src, 2, Variant.TILE_2X2).onEach { made += it.bitmap }
            if (full) variants += ImageOps.tiles(src, 3, Variant.TILE_3X3).onEach { made += it.bitmap }
            if (paranoid && luma < 0.5f) {
                val brightSrc = keep(ImageOps.brighten(src, luma))
                variants += ImageOps.tiles(brightSrc, 3, Variant.TILE_3X3_LIGHT).onEach { made += it.bitmap }
            }
        }

        val faces = mutableListOf<FaceObs>()
        for (v in variants) {
            currentCoroutineContext().ensureActive()
            faces += det.faces(v, accurate = true)
        }

        val minBody = if (paranoid) 0.6f else 0.7f
        val bodyInputs = mutableListOf(variants[0], variants[1])
        night?.let { bodyInputs += ImageOps.whole(Variant.NIGHT, it) }
        bodyInputs += ImageOps.halves(base).onEach { made += it.bitmap }
        bodyInputs += rotated.filter { it.variant != Variant.ROTATED_180 }
        val bodies = bodyInputs.mapNotNull { currentCoroutineContext().ensureActive(); det.body(it, minBody) }

        val coverage = maxOf(det.personCoverage(base), det.personCoverage(bright))

        val labelMap = HashMap<String, Float>()
        for (b in listOfNotNull(base, bright, equalized)) {
            for (l in det.labels(b)) labelMap[l.text] = maxOf(labelMap[l.text] ?: 0f, l.confidence)
        }

        made.forEach { if (it !== base && it !== hi) it.recycle() }
        return FrameObs(timeMs, faces, bodies, coverage, labelMap.map { LabelObs(it.key, it.value) }, luma, pass)
    }

    // ---------------------------------------------------------------- videos

    private suspend fun analyzeVideo(uri: Uri, key: String, level: Sensitivity, deepPref: Boolean, onProgress: (Progress) -> Unit): Output {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val rotation = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val deep = deepPref || level == Sensitivity.PARANOID
            val paranoid = level == Sensitivity.PARANOID
            val full = paranoid || level == Sensitivity.SUSPICIOUS

            fun frame(ms: Long, maxDim: Int): Bitmap? {
                val raw = runCatching {
                    r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, maxDim, maxDim)
                }.getOrNull() ?: runCatching { r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()
                ?: return null
                val scaled = ImageOps.scaleDown(raw, maxDim)
                if (scaled !== raw) raw.recycle()
                var b = ImageOps.ensureArgb(scaled)
                if (b !== scaled) scaled.recycle()
                // Some devices hand back frames without applying the rotation flag.
                val looksUnrotated = (vw > vh) == (b.width > b.height)
                if ((rotation == 90 || rotation == 270) && looksUnrotated && vw != vh) {
                    val rb = ImageOps.rotate(b, rotation); if (rb !== b) b.recycle(); b = rb
                }
                return b
            }

            val frames = mutableListOf<FrameObs>()
            val thumbs = mutableListOf<Timeline.Thumb>()
            val top = TopFrames(8)
            val passes = mutableListOf<String>()
            var examined = 0
            var lastPreview = 0L

            val skimStep = when {
                duration > 30 * 60_000 -> 2000L
                duration > 15 * 60_000 -> 1500L
                else -> 1000L
            }
            val skimTimes = stepTimes(0, duration, skimStep)
            val sweepTimes = if (deep) stepTimes(skimStep / 2, duration, skimStep) else emptyList()
            val zoomTimes = if (full) stepTimes(skimStep / 4, duration, if (paranoid) 3000L else 5000L) else emptyList()
            val firstStageTotal = (skimTimes.size * 6 + sweepTimes.size * 2 + zoomTimes.size * 9).coerceAtLeast(1)
            var done = 0

            suspend fun record(obs: FrameObs, bmp: Bitmap, units: Int, passName: String) {
                frames += obs
                examined++
                val (s, rs) = Scoring.scoreFrame(obs, level.labelConfidence)
                top.offer(obs, s, rs) { ImageOps.scaleDown(bmp, 1280).let { if (it === bmp) bmp.copy(Bitmap.Config.ARGB_8888, false) else it } }
                done += units
                val now = System.currentTimeMillis()
                if (now - lastPreview > 350) {
                    lastPreview = now
                    onProgress(Progress(0.7f * done / firstStageTotal, passName, ImageOps.scaleDown(bmp, 480).let { if (it === bmp) bmp.copy(Bitmap.Config.ARGB_8888, false) else it }))
                }
            }

            // Pass 1 — Skim
            passes += "Skim 1×/${skimStep / 1000.0}s (${skimTimes.size} frames)"
            for ((i, t) in skimTimes.withIndex()) {
                currentCoroutineContext().ensureActive()
                val b = frame(t, 960) ?: continue
                val luma = ImageOps.meanLuma(b)
                thumbs += Timeline.Thumb(t, ImageOps.thumb(b), luma)
                val base = ImageOps.whole(Variant.ORIGINAL, b)
                val faces = det.faces(base, accurate = true).toMutableList()
                val bright = if (luma < 0.45f || paranoid) ImageOps.brighten(b, luma) else null
                bright?.let { faces += det.faces(ImageOps.whole(Variant.BRIGHTENED, it), accurate = true) }
                if (paranoid) {
                    for (deg in intArrayOf(90, 270)) {
                        val rb = ImageOps.rotate(b, deg)
                        faces += det.faces(VariantImage(if (deg == 90) Variant.ROTATED_90 else Variant.ROTATED_270, rb) { ImageOps.unrotate(it, deg) }, accurate = false)
                        rb.recycle()
                    }
                }
                val bodies = listOfNotNull(
                    det.body(base, if (paranoid) 0.6f else 0.7f),
                    bright?.let { det.body(ImageOps.whole(Variant.BRIGHTENED, it), 0.65f) }
                )
                val coverage = maxOf(det.personCoverage(b), bright?.let { det.personCoverage(it) } ?: 0f)
                val labels = if (i % (if (paranoid) 2 else 3) == 0) det.labels(bright ?: b) else emptyList()
                bright?.recycle()
                record(FrameObs(t, faces, bodies, coverage, labels, luma, "Skim"), b, 6, "Skim — 1 frame/sec")
                b.recycle()
            }

            // Pass 2 — Sweep (in-between frames)
            if (sweepTimes.isNotEmpty()) {
                passes += "Sweep — in-between frames (${sweepTimes.size})"
                for (t in sweepTimes) {
                    currentCoroutineContext().ensureActive()
                    val b = frame(t, 720) ?: continue
                    val luma = ImageOps.meanLuma(b)
                    thumbs += Timeline.Thumb(t, ImageOps.thumb(b), luma)
                    val faces = det.faces(ImageOps.whole(Variant.ORIGINAL, b), accurate = false)
                    val coverage = det.personCoverage(b)
                    record(FrameObs(t, faces, emptyList(), coverage, emptyList(), luma, "Sweep"), b, 2, "Sweep — in-between frames")
                    b.recycle()
                }
            }

            // Pass 3 — Zoom tiles
            if (zoomTimes.isNotEmpty()) {
                passes += "Zoom 3×3 tiles (${zoomTimes.size} frames)"
                for (t in zoomTimes) {
                    currentCoroutineContext().ensureActive()
                    val b = frame(t, 1920) ?: continue
                    val luma = ImageOps.meanLuma(b)
                    val faces = mutableListOf<FaceObs>()
                    val tiles = ImageOps.tiles(b, 3, Variant.TILE_3X3)
                    for (tile in tiles) { faces += det.faces(tile, accurate = false); tile.bitmap.recycle() }
                    record(FrameObs(t, faces, emptyList(), 0f, emptyList(), luma, "Zoom"), b, 9, "Zoom — searching the background")
                    b.recycle()
                }
            }

            // Timeline: movement + lighting
            val motion = Timeline.motion(thumbs, paranoid)
            val lighting = Timeline.lighting(thumbs)

            // Pass 4 — Frame-step around every signal
            val signalTimes = buildList {
                frames.filter { Scoring.scoreFrame(it, level.labelConfidence).first > 0 }
                    .sortedByDescending { Scoring.scoreFrame(it, level.labelConfidence).first }
                    .forEach { it.timeMs?.let(::add) }
                motion.forEach { add(it.timeMs) }
                lighting.forEach { add(it.timeMs) }
            }.distinct()
            val window = if (deep) 1500L else 1000L
            val step = if (deep) 200L else 250L
            val cap = if (deep) 260 else 90
            val already = frames.mapNotNull { it.timeMs }.toHashSet()
            val refineTimes = mutableListOf<Long>()
            for (s in signalTimes) {
                if (refineTimes.size >= cap) break
                for (t in Timeline.refineWindows(listOf(s), duration, window, step)) {
                    if (refineTimes.size >= cap) break
                    if (t !in already && t !in refineTimes) refineTimes += t
                }
            }
            if (refineTimes.isNotEmpty()) {
                passes += "Frame-step 5×/sec around ${signalTimes.size} moments (${refineTimes.size} frames, full battery)"
                for ((i, t) in refineTimes.sorted().withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val b = frame(t, 1280) ?: continue
                    val obs = examineStill(b, null, level, t, "Frame-step", allRotations = false, zoom = full)
                    frames += obs
                    examined++
                    val (s, rs) = Scoring.scoreFrame(obs, level.labelConfidence)
                    top.offer(obs, s, rs) { b.copy(Bitmap.Config.ARGB_8888, false) }
                    val now = System.currentTimeMillis()
                    if (now - lastPreview > 350) {
                        lastPreview = now
                        onProgress(Progress(0.7f + 0.3f * (i + 1) / refineTimes.size, "Frame-step — slow motion around signals", ImageOps.scaleDown(b, 480).let { if (it === b) b.copy(Bitmap.Config.ARGB_8888, false) else it }))
                    }
                    b.recycle()
                }
            }

            val result = Scoring.scoreFile(frames, motion, lighting, level.labelConfidence)
            // Motion/lighting-only flags still need a picture to look at.
            if (top.items.isEmpty()) {
                (motion.map { it.timeMs } + lighting.map { it.timeMs }).take(3).forEach { t ->
                    frame(t, 1280)?.let { b -> top.items += Kept(FrameObs(t, pass = "Timeline"), 1, listOf(Reason("motion", "Movement / change here", 0, Severity.MEDIUM, t)), b) }
                }
            }
            val hits = saveHits(top, key)
            val meta = videoMeta(r)
            return Output(result.score, result.reasons, hits, examined, passes, duration, meta.first, meta.second, meta.third)
        } finally {
            runCatching { r.release() }
        }
    }

    private fun stepTimes(start: Long, duration: Long, step: Long): List<Long> {
        if (duration <= 0) return listOf(0L)
        val out = mutableListOf<Long>()
        var t = start
        while (t < duration) { out += t; t += step }
        if (out.isEmpty()) out += 0L
        return out
    }

    private fun saveHits(top: TopFrames, key: String): List<Hit> {
        val safe = key.hashCode().toUInt().toString(16)
        val sorted = top.items.sortedWith(compareByDescending<Kept> { it.score }.thenBy { it.obs.timeMs ?: 0 })
        return sorted.mapIndexed { i, k ->
            val f = File(hitsDir, "${safe}_${System.currentTimeMillis()}_$i.jpg")
            HitRenderer.render(k.bitmap, k.obs, k.score, k.reasons, f)
            k.bitmap.recycle()
            Hit(f.absolutePath, k.obs.timeMs, k.score, k.reasons.sortedByDescending { it.points }.take(2).joinToString(" • ") { it.text })
        }.also { top.items.clear() }
    }

    // ---------------------------------------------------------------- metadata

    private fun photoMeta(uri: Uri): Triple<Long?, String?, String?> = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val exif = ExifInterface(input)
            val dt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            val taken = dt?.let { runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it)?.time }.getOrNull() }
            val ll = exif.latLong
            val loc = ll?.let { "%.5f, %.5f".format(Locale.US, it[0], it[1]) }
            val device = listOfNotNull(exif.getAttribute(ExifInterface.TAG_MAKE), exif.getAttribute(ExifInterface.TAG_MODEL)).joinToString(" ").ifBlank { null }
            Triple(taken, loc, device)
        }
    }.getOrDefault(Triple(null, null, null))

    private fun videoMeta(r: MediaMetadataRetriever): Triple<Long?, String?, String?> = runCatching {
        val date = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { d ->
            listOf("yyyyMMdd'T'HHmmss.SSS'Z'", "yyyyMMdd'T'HHmmss'Z'", "yyyyMMdd'T'HHmmss").firstNotNullOfOrNull { p ->
                runCatching { SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(d)?.time }.getOrNull()
            }?.takeIf { it > 315532800000L } // ignore the 1904/1970 placeholder dates some cameras write
        }
        val loc = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { raw ->
            Regex("([+-]\\d+\\.\\d+)([+-]\\d+\\.\\d+)").find(raw)?.let { m -> "${m.groupValues[1].toDouble()}, ${m.groupValues[2].toDouble()}" }
        }
        Triple(date, loc, null)
    }.getOrDefault(Triple(null, null, null))
}
