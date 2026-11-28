package com.outbox.factcheck.analysis

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream

/** Draws what was found onto the frame: face brackets, body boxes, timestamp, score. */
object HitRenderer {
    private const val CYAN = 0xFF38F2FF.toInt()
    private const val MAGENTA = 0xFFFF3D9A.toInt()
    private const val AMBER = 0xFFFFC24B.toInt()

    fun render(src: Bitmap, obs: FrameObs, score: Int, reasons: List<Reason>, out: File) {
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(bmp)
        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
        val stroke = (minOf(w, h) / 220f).coerceAtLeast(2f)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = MAGENTA; strokeWidth = stroke
            pathEffect = DashPathEffect(floatArrayOf(stroke * 4, stroke * 3), 0f)
        }
        for (b in Scoring.mergeBodies(obs.bodies)) {
            c.drawRect(RectF(b.box.left * w, b.box.top * h, b.box.right * w, b.box.bottom * h), bodyPaint)
        }

        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke * 1.4f; strokeCap = Paint.Cap.ROUND }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = (minOf(w, h) / 34f).coerceAtLeast(14f); typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
        for (cluster in Scoring.mergeFaces(obs.faces)) {
            val f = cluster.maxBy { it.box.area }
            val r = RectF(f.box.left * w, f.box.top * h, f.box.right * w, f.box.bottom * h)
            val families = cluster.map { it.variant.family }.toSet()
            facePaint.color = if (Variant.Family.PLAIN in families) CYAN else AMBER
            brackets(c, r, facePaint)
            tagPaint.color = facePaint.color
            val tag = when {
                Variant.Family.PLAIN in families -> "FACE"
                Variant.Family.LIGHT in families -> "FACE · DARK"
                Variant.Family.ZOOM in families -> "FACE · SMALL"
                else -> "FACE · ANGLE"
            }
            c.drawText(tag, r.left, (r.top - stroke * 2).coerceAtLeast(tagPaint.textSize), tagPaint)
        }

        // Header band
        val band = Paint().apply { color = 0xB305060B.toInt() }
        val ts = tagPaint.textSize * 1.15f
        c.drawRect(0f, 0f, w, ts * 1.9f, band)
        val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = ts; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); color = CYAN }
        val time = obs.timeMs?.let { " @ ${formatTime(it)}" } ?: ""
        c.drawText("FACT CHECK  ·  SCORE $score$time", ts * 0.6f, ts * 1.3f, head)
        head.color = 0xFFE8FBFF.toInt(); head.textSize = ts * 0.75f
        val line = reasons.sortedByDescending { it.points }.take(2).joinToString("  ·  ") { it.text }
        c.drawRect(0f, h - ts * 1.6f, w, h, band)
        c.drawText(line.take(90), ts * 0.6f, h - ts * 0.5f, head)

        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
    }

    private fun brackets(c: Canvas, r: RectF, p: Paint) {
        val l = minOf(r.width(), r.height()) * 0.28f
        c.drawLine(r.left, r.top, r.left + l, r.top, p); c.drawLine(r.left, r.top, r.left, r.top + l, p)
        c.drawLine(r.right, r.top, r.right - l, r.top, p); c.drawLine(r.right, r.top, r.right, r.top + l, p)
        c.drawLine(r.left, r.bottom, r.left + l, r.bottom, p); c.drawLine(r.left, r.bottom, r.left, r.bottom - l, p)
        c.drawLine(r.right, r.bottom, r.right - l, r.bottom, p); c.drawLine(r.right, r.bottom, r.right, r.bottom - l, p)
    }

    fun formatTime(ms: Long): String {
        val s = ms / 1000
        val frac = (ms % 1000) / 100
        return "%d:%02d.%d".format(s / 60, s % 60, frac)
    }
}
