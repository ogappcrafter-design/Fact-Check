package com.outbox.factcheck.analysis

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** A processed copy of a frame plus how to map its detections back onto the original frame. */
class VariantImage(val variant: Variant, val bitmap: Bitmap, val mapBack: (Box) -> Box)

object ImageOps {

    fun decode(cr: ContentResolver, uri: Uri, maxDim: Int): Bitmap {
        val src = ImageDecoder.createSource(cr, uri)
        return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val w = info.size.width
            val h = info.size.height
            val scale = max(w, h).toFloat() / maxDim
            if (scale > 1f) decoder.setTargetSize((w / scale).roundToInt().coerceAtLeast(1), (h / scale).roundToInt().coerceAtLeast(1))
        }.let { ensureArgb(it) }
    }

    fun ensureArgb(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)

    fun scaleDown(b: Bitmap, maxDim: Int): Bitmap {
        val m = max(b.width, b.height)
        if (m <= maxDim) return b
        val s = maxDim.toFloat() / m
        return Bitmap.createScaledBitmap(b, (b.width * s).roundToInt().coerceAtLeast(1), (b.height * s).roundToInt().coerceAtLeast(1), true)
    }

    fun meanLuma(b: Bitmap): Float {
        val small = Bitmap.createScaledBitmap(b, 32, 32, true)
        val px = IntArray(32 * 32)
        small.getPixels(px, 0, 32, 0, 0, 32, 32)
        if (small !== b) small.recycle()
        var s = 0f
        for (p in px) s += luma(p)
        return s / px.size / 255f
    }

    /** Tiny grayscale fingerprint for motion detection. */
    fun thumb(b: Bitmap, w: Int = 48, h: Int = 27): FloatArray {
        val small = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== b) small.recycle()
        return FloatArray(px.size) { luma(px[it]) / 255f }
    }

    private fun luma(p: Int): Float {
        val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val bl = p and 0xff
        return 0.299f * r + 0.587f * g + 0.114f * bl
    }

    private inline fun mapPixels(src: Bitmap, f: (r: Int, g: Int, b: Int) -> Int): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val p = px[i]
            px[i] = f((p shr 16) and 0xff, (p shr 8) and 0xff, p and 0xff)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun rgb(r: Int, g: Int, b: Int) =
        (0xff shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** Gamma lift; strength picked from how dark the frame is. */
    fun brighten(src: Bitmap, meanLuma: Float): Bitmap {
        val gamma = when {
            meanLuma < 0.15f -> 0.35f
            meanLuma < 0.30f -> 0.5f
            meanLuma < 0.45f -> 0.7f
            else -> 0.85f
        }
        val lut = IntArray(256) { (255f * (it / 255f).pow(gamma)).roundToInt() }
        return mapPixels(src) { r, g, b -> rgb(lut[r], lut[g], lut[b]) }
    }

    /** Aggressive low-light boost: strong gamma plus gain. Noisy on purpose — it reveals shapes. */
    fun night(src: Bitmap): Bitmap {
        val lut = IntArray(256) { (255f * ((it / 255f).pow(0.3f) * 1.25f)).roundToInt().coerceAtMost(255) }
        return mapPixels(src) { r, g, b -> rgb(lut[r], lut[g], lut[b]) }
    }

    /** Histogram equalization on luminance — pulls detail out of flat, foggy, or backlit shots. */
    fun equalize(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        for (p in px) hist[luma(p).roundToInt().coerceIn(0, 255)]++
        val cdf = IntArray(256)
        var acc = 0
        for (i in 0..255) { acc += hist[i]; cdf[i] = acc }
        val cdfMin = cdf.firstOrNull { it > 0 } ?: 0
        val denom = (px.size - cdfMin).coerceAtLeast(1)
        val lut = IntArray(256) { (((cdf[it] - cdfMin).toFloat() / denom) * 255f).roundToInt().coerceIn(0, 255) }
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xff; val g = (p shr 8) and 0xff; val b = p and 0xff
            val y = luma(p).roundToInt().coerceIn(0, 255)
            val ratio = if (y == 0) 1f else lut[y].toFloat() / y
            px[i] = rgb((r * ratio).roundToInt(), (g * ratio).roundToInt(), (b * ratio).roundToInt())
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    fun grayscale(src: Bitmap): Bitmap = mapPixels(src) { r, g, b ->
        val y = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt()
        rgb(y, y, y)
    }

    /** Unsharp-style 3x3 sharpen. */
    fun sharpen(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val inp = IntArray(w * h)
        src.getPixels(inp, 0, w, 0, 0, w, h)
        val out = inp.copyOf()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                var r = 5 * ((inp[i] shr 16) and 0xff)
                var g = 5 * ((inp[i] shr 8) and 0xff)
                var b = 5 * (inp[i] and 0xff)
                for (n in intArrayOf(i - 1, i + 1, i - w, i + w)) {
                    r -= (inp[n] shr 16) and 0xff
                    g -= (inp[n] shr 8) and 0xff
                    b -= inp[n] and 0xff
                }
                out[i] = rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    /** Box found in a rotated image → box in the original image (all normalized 0..1). */
    fun unrotate(b: Box, degrees: Int): Box = when (degrees) {
        90 -> Box(left = b.top, top = 1f - b.right, right = b.bottom, bottom = 1f - b.left)
        270 -> Box(left = 1f - b.bottom, top = b.left, right = 1f - b.top, bottom = b.right)
        180 -> Box(left = 1f - b.right, top = 1f - b.bottom, right = 1f - b.left, bottom = 1f - b.top)
        else -> b
    }

    /** Overlapping tiles so nothing on a seam is missed. Each tile is upscaled for the detector. */
    fun tiles(src: Bitmap, n: Int, variant: Variant, overlap: Float = 0.18f, minTile: Int = 480): List<VariantImage> {
        val w = src.width; val h = src.height
        val tw = (w / n.toFloat() * (1 + overlap)).roundToInt().coerceAtMost(w)
        val th = (h / n.toFloat() * (1 + overlap)).roundToInt().coerceAtMost(h)
        val out = mutableListOf<VariantImage>()
        for (iy in 0 until n) for (ix in 0 until n) {
            val x0 = if (n == 1) 0 else ((w - tw) * ix / (n - 1f)).roundToInt()
            val y0 = if (n == 1) 0 else ((h - th) * iy / (n - 1f)).roundToInt()
            var tile = Bitmap.createBitmap(src, x0, y0, tw, th)
            val m = max(tw, th)
            if (m < minTile) {
                val s = minTile.toFloat() / m
                tile = Bitmap.createScaledBitmap(tile, (tw * s).roundToInt(), (th * s).roundToInt(), true)
            }
            val fx = x0.toFloat() / w; val fy = y0.toFloat() / h
            val fw = tw.toFloat() / w; val fh = th.toFloat() / h
            out += VariantImage(variant, tile) { b ->
                Box(fx + b.left * fw, fy + b.top * fh, fx + b.right * fw, fy + b.bottom * fh)
            }
        }
        return out
    }

    /** Left and right halves — lets single-person detectors find a second person. */
    fun halves(src: Bitmap): List<VariantImage> {
        val w = src.width; val h = src.height
        val hw = (w * 0.6f).roundToInt()
        val left = Bitmap.createBitmap(src, 0, 0, hw, h)
        val right = Bitmap.createBitmap(src, w - hw, 0, hw, h)
        val f = hw.toFloat() / w
        val off = (w - hw).toFloat() / w
        return listOf(
            VariantImage(Variant.HALF, left) { b -> Box(b.left * f, b.top, b.right * f, b.bottom) },
            VariantImage(Variant.HALF, right) { b -> Box(off + b.left * f, b.top, off + b.right * f, b.bottom) }
        )
    }

    fun whole(variant: Variant, b: Bitmap) = VariantImage(variant, b) { it }
}
