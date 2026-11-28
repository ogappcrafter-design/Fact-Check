package com.outbox.factcheck.analysis

import kotlin.math.abs

/**
 * Finds movement and lighting changes across sampled video frames.
 * Each frame is reduced to a tiny grayscale thumbnail (e.g. 48x27 floats, 0..1).
 * Pure Kotlin so it is unit-tested off-device.
 */
object Timeline {

    data class Thumb(val timeMs: Long, val pixels: FloatArray, val meanLuma: Float)

    fun motion(thumbs: List<Thumb>, paranoid: Boolean): List<MotionEvent> {
        if (thumbs.size < 3) return emptyList()
        val sorted = thumbs.sortedBy { it.timeMs }
        val diffs = (1 until sorted.size).map { i -> meanAbsDiff(sorted[i - 1].pixels, sorted[i].pixels) }
        val median = diffs.sorted()[diffs.size / 2]
        // A camera that's moving around has a high median; only spikes above "normal" count.
        val factor = if (paranoid) 2.2f else 3.2f
        val floor = if (paranoid) 0.025f else 0.045f
        val threshold = maxOf(median * factor, floor)
        val events = mutableListOf<MotionEvent>()
        var lastEventTime = -10_000L
        for (i in diffs.indices) {
            val d = diffs[i]
            val t = sorted[i + 1].timeMs
            if (d >= threshold && t - lastEventTime > 1500) {
                events += MotionEvent(t, d)
                lastEventTime = t
            }
        }
        // If nearly every step "moves", the camera itself was moving — not a useful signal.
        return if (events.size > diffs.size * 0.5f) emptyList() else events
    }

    fun lighting(thumbs: List<Thumb>): List<LightingEvent> {
        val sorted = thumbs.sortedBy { it.timeMs }
        val out = mutableListOf<LightingEvent>()
        for (i in 1 until sorted.size) {
            val a = sorted[i - 1].meanLuma
            val b = sorted[i].meanLuma
            if (abs(b - a) > 0.18f && (sorted[i].timeMs - sorted[i - 1].timeMs) < 3000) {
                out += LightingEvent(sorted[i].timeMs, a, b)
            }
        }
        return out
    }

    fun meanAbsDiff(a: FloatArray, b: FloatArray): Float {
        val n = minOf(a.size, b.size)
        if (n == 0) return 0f
        var s = 0f
        for (i in 0 until n) s += abs(a[i] - b[i])
        return s / n
    }

    /** Times worth a slow, frame-by-frame second look: every signal ±window. */
    fun refineWindows(signalTimes: List<Long>, durationMs: Long, windowMs: Long, stepMs: Long): List<Long> {
        val out = sortedSetOf<Long>()
        for (t in signalTimes) {
            var x = (t - windowMs).coerceAtLeast(0)
            val end = (t + windowMs).coerceAtMost(durationMs)
            while (x <= end) { out += x; x += stepMs }
        }
        return out.toList()
    }
}
