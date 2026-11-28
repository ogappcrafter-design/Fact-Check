package com.outbox.factcheck.analysis

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Turns raw detector output into a suspicion score + human-readable reasons.
 *
 * Philosophy: "that COULD be something, Kayla checks before it's ruled out."
 * Every signal adds points; weak signals still count. Nothing here ever clears a file
 * that had a signal at Paranoid level — it only ranks how loudly it gets flagged.
 */
object Scoring {

    // ML Kit base-model labels that can indicate people, bodies, closeness or a private setting.
    val PERSON_LABELS = setOf(
        "Person", "Selfie", "Crowd", "Team", "Smile", "Fun", "Hand", "Skin", "Muscle", "Beard",
        "Eyelash", "Hair", "Arm", "Leg", "Finger", "Shoulder", "Lip", "Ear", "Tattoo", "Child",
        "Baby", "Bride", "Love", "Dance", "Party", "Sitting", "Sleep", "Standing", "Event"
    )
    val CLOSENESS_LABELS = setOf("Love", "Dance", "Bride", "Wedding", "Party", "Sleep", "Romance", "Kiss", "Hug")
    val PRIVATE_SETTING_LABELS = setOf(
        "Bed", "Bedroom", "Couch", "Sofa", "Curtain", "Bathroom", "Bathtub", "Shower", "Pillow",
        "Blanket", "Car", "Vehicle", "Motel", "Hotel", "Room", "Night", "Darkness"
    )
    val CLOTHING_LABELS = setOf("Swimwear", "Underwear", "Lingerie", "Shorts", "Bikini", "Brassiere")

    data class Result(val score: Int, val reasons: List<Reason>, val peakFrame: FrameObs?)

    fun scoreFrame(f: FrameObs, labelThreshold: Float): Pair<Int, List<Reason>> {
        val reasons = mutableListOf<Reason>()
        val t = f.timeMs

        val faces = mergeFaces(f.faces)
        if (faces.isNotEmpty()) {
            reasons += Reason("face", if (faces.size == 1) "A face" else "${faces.size} faces", 25 + (faces.size - 1).coerceAtMost(3) * 20, Severity.STRONG, t)

            val families = faces.map { cluster -> cluster.map { it.variant.family }.toSet() }
            if (families.any { Variant.Family.PLAIN !in it && Variant.Family.LIGHT in it })
                reasons += Reason("dark_face", "Face only visible after brightening (hidden in low light)", 12, Severity.MEDIUM, t)
            if (families.any { it == setOf(Variant.Family.ZOOM) })
                reasons += Reason("small_face", "Small or distant face — only found when zoomed in", 12, Severity.MEDIUM, t)
            if (families.any { it == setOf(Variant.Family.ROTATED) })
                reasons += Reason("angled_face", "Face at a sideways angle (lying down or leaning)", 12, Severity.MEDIUM, t)

            val reps = faces.map { cluster -> cluster.maxBy { it.box.area } }
            var closest = Float.MAX_VALUE
            var bothEyesClosed = false
            for (i in reps.indices) for (j in i + 1 until reps.size) {
                val a = reps[i]; val b = reps[j]
                val scale = (a.box.width + b.box.width) / 2f
                if (scale <= 0f) continue
                val d = hypot(a.box.cx - b.box.cx, a.box.cy - b.box.cy) / scale
                if (d < closest) {
                    closest = d
                    bothEyesClosed = (a.eyesOpen ?: 1f) < 0.35f && (b.eyesOpen ?: 1f) < 0.35f
                }
            }
            when {
                closest < 1.6f -> reasons += Reason("touching", "Faces touching or overlapping", 35, Severity.STRONG, t)
                closest < 3.0f -> reasons += Reason("close", "Faces very close together", 25, Severity.STRONG, t)
                closest < 5.0f -> reasons += Reason("near", "Two people near each other", 12, Severity.MEDIUM, t)
            }
            if (closest < 3.0f && bothEyesClosed)
                reasons += Reason("eyes_closed", "Both faces close with eyes closed", 15, Severity.STRONG, t)
            if (reps.any { kotlin.math.abs(it.headTilt) > 25f } && reps.size >= 2)
                reasons += Reason("tilt", "Head tilted toward someone", 8, Severity.WEAK, t)
        }

        val bodies = mergeBodies(f.bodies)
        if (bodies.isNotEmpty()) {
            reasons += Reason("body", if (bodies.size == 1) "A human body/figure" else "${bodies.size} human figures", 20 + (bodies.size - 1).coerceAtMost(2) * 20, Severity.STRONG, t)
            if (faces.isEmpty())
                reasons += Reason("faceless", "Figure with face hidden or turned away", 12, Severity.MEDIUM, t)
        }

        if (f.personCoverage >= 0.03f) {
            reasons += Reason("silhouette", "Person-shaped area ≈${(f.personCoverage * 100).toInt()}% of frame", 15, Severity.MEDIUM, t)
            if (f.personCoverage >= 0.25f) reasons += Reason("silhouette_big", "Large person in frame", 8, Severity.WEAK, t)
        } else if (f.personCoverage >= 0.008f) {
            reasons += Reason("silhouette_tiny", "Faint person-shaped area", 6, Severity.WEAK, t)
        }

        val labels = f.labels.filter { it.confidence >= labelThreshold }
        val names = labels.map { it.text }.toSet()
        val personHits = names.intersect(PERSON_LABELS)
        if (personHits.isNotEmpty())
            reasons += Reason("labels", "Scene shows: ${personHits.take(4).joinToString(", ")}", min(personHits.size * 8, 24), Severity.WEAK, t)
        val closeHits = names.intersect(CLOSENESS_LABELS)
        if (closeHits.isNotEmpty())
            reasons += Reason("closeness", "Closeness cue: ${closeHits.joinToString(", ")}", 10, Severity.MEDIUM, t)
        val anyPerson = faces.isNotEmpty() || bodies.isNotEmpty() || f.personCoverage >= 0.008f || personHits.isNotEmpty()
        val settingHits = names.intersect(PRIVATE_SETTING_LABELS)
        if (settingHits.isNotEmpty())
            reasons += Reason("setting", "Private setting: ${settingHits.take(3).joinToString(", ")}", if (anyPerson) 12 else 4, if (anyPerson) Severity.MEDIUM else Severity.WEAK, t)
        val clothingHits = names.intersect(CLOTHING_LABELS)
        if (clothingHits.isNotEmpty())
            reasons += Reason("clothing", "Clothing cue: ${clothingHits.joinToString(", ")}", 10, Severity.MEDIUM, t)

        if (f.meanLuma < 0.12f && anyPerson)
            reasons += Reason("dark_scene", "Very dark scene with a possible person", 6, Severity.WEAK, t)

        return reasons.sumOf { it.points } to reasons
    }

    /**
     * Whole-file score: the single most suspicious frame, plus bonuses for how often
     * signals repeat and for video timeline events.
     */
    fun scoreFile(
        frames: List<FrameObs>,
        motion: List<MotionEvent> = emptyList(),
        lighting: List<LightingEvent> = emptyList(),
        labelThreshold: Float = 0.5f
    ): Result {
        var best = 0
        var bestReasons = emptyList<Reason>()
        var peak: FrameObs? = null
        var framesWithSignal = 0
        for (f in frames) {
            val (s, r) = scoreFrame(f, labelThreshold)
            if (s > 0) framesWithSignal++
            if (s > best) { best = s; bestReasons = r; peak = f }
        }
        val reasons = bestReasons.toMutableList()

        if (frames.size > 1 && framesWithSignal >= 3) {
            val pts = min(framesWithSignal * 2, 15)
            reasons += Reason("repeat", "Signals repeat across $framesWithSignal moments", pts, Severity.MEDIUM)
        }
        if (motion.isNotEmpty()) {
            val top = motion.sortedByDescending { it.strength }.take(3)
            reasons += Reason(
                "motion",
                "Movement in otherwise still footage (${motion.size} burst${if (motion.size > 1) "s" else ""})",
                min(22 + (motion.size - 1) * 8, 38),
                Severity.MEDIUM,
                top.first().timeMs
            )
        }
        lighting.firstOrNull()?.let {
            reasons += Reason("lights", "Lighting changed suddenly (lights on/off, door, screen)", 10, Severity.MEDIUM, it.timeMs)
        }

        val total = min(reasons.sumOf { it.points }, 100)
        return Result(total, reasons.sortedByDescending { it.points }, peak)
    }

    /** Group face detections from different variants that are the same face. */
    fun mergeFaces(faces: List<FaceObs>): List<List<FaceObs>> {
        val clusters = mutableListOf<MutableList<FaceObs>>()
        for (f in faces.sortedByDescending { it.box.area }) {
            val home = clusters.firstOrNull { c -> c.any { it.box.iou(f.box) > 0.3f || centerInside(f.box, it.box) } }
            if (home != null) home += f else clusters += mutableListOf(f)
        }
        return clusters
    }

    fun mergeBodies(bodies: List<BodyObs>): List<BodyObs> {
        val kept = mutableListOf<BodyObs>()
        for (b in bodies.sortedByDescending { it.likelihood }) {
            if (kept.none { it.box.iou(b.box) > 0.35f || centerInside(b.box, it.box) }) kept += b
        }
        return kept
    }

    private fun centerInside(a: Box, b: Box) =
        a.cx in b.left..b.right && a.cy in b.top..b.bottom && max(a.area, b.area) / max(min(a.area, b.area), 1e-6f) < 6f
}

enum class Sensitivity(val label: String, val threshold: Int, val labelConfidence: Float, val blurb: String) {
    PARANOID("Paranoid", 8, 0.35f, "Anything that could be something. Expect lots of flags."),
    SUSPICIOUS("Suspicious", 22, 0.45f, "Any person, figure, or movement."),
    CAREFUL("Careful", 45, 0.55f, "Two people, or a person plus another clue."),
    RELAXED("Relaxed", 65, 0.65f, "Only close contact or several strong clues.");
}
