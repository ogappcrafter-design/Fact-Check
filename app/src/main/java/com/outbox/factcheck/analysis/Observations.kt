package com.outbox.factcheck.analysis

/** Normalized box, coordinates 0..1 relative to the frame it was found in. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2f
    val cy get() = (top + bottom) / 2f
    val area get() = width.coerceAtLeast(0f) * height.coerceAtLeast(0f)

    fun iou(o: Box): Float {
        val ix = (minOf(right, o.right) - maxOf(left, o.left)).coerceAtLeast(0f)
        val iy = (minOf(bottom, o.bottom) - maxOf(top, o.top)).coerceAtLeast(0f)
        val inter = ix * iy
        val union = area + o.area - inter
        return if (union <= 0f) 0f else inter / union
    }
}

/** Which version of the frame produced a detection. Matters: "only visible when brightened" is its own clue. */
enum class Variant(val label: String, val family: Family) {
    ORIGINAL("Original", Family.PLAIN),
    BRIGHTENED("Brightened", Family.LIGHT),
    EQUALIZED("Contrast-equalized", Family.LIGHT),
    NIGHT("Night boost", Family.LIGHT),
    SHARPENED("Sharpened", Family.PLAIN),
    GRAYSCALE("Grayscale", Family.PLAIN),
    ROTATED_90("Rotated 90°", Family.ROTATED),
    ROTATED_270("Rotated 270°", Family.ROTATED),
    ROTATED_180("Upside down", Family.ROTATED),
    TILE_2X2("Zoom 2×2", Family.ZOOM),
    TILE_3X3("Zoom 3×3", Family.ZOOM),
    TILE_3X3_LIGHT("Zoom 3×3 brightened", Family.ZOOM),
    HALF("Split halves", Family.ZOOM);

    enum class Family { PLAIN, LIGHT, ROTATED, ZOOM }
}

data class FaceObs(
    val box: Box,
    val variant: Variant,
    val eyesOpen: Float? = null,
    val smiling: Float? = null,
    val headTilt: Float = 0f
)

data class BodyObs(val box: Box, val variant: Variant, val likelihood: Float)

data class LabelObs(val text: String, val confidence: Float)

/** Everything the detectors saw in one frame (photo = one frame, video = many). */
data class FrameObs(
    val timeMs: Long?,
    val faces: List<FaceObs> = emptyList(),
    val bodies: List<BodyObs> = emptyList(),
    val personCoverage: Float = 0f,
    val labels: List<LabelObs> = emptyList(),
    val meanLuma: Float = 0.5f,
    val pass: String = "Skim"
)

/** Video-only timeline events. */
data class MotionEvent(val timeMs: Long, val strength: Float)
data class LightingEvent(val timeMs: Long, val from: Float, val to: Float)

enum class Severity { WEAK, MEDIUM, STRONG }

data class Reason(val code: String, val text: String, val points: Int, val severity: Severity, val timeMs: Long? = null)
