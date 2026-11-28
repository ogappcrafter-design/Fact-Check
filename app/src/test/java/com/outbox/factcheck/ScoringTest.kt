package com.outbox.factcheck

import com.outbox.factcheck.analysis.BodyObs
import com.outbox.factcheck.analysis.Box
import com.outbox.factcheck.analysis.FaceObs
import com.outbox.factcheck.analysis.FrameObs
import com.outbox.factcheck.analysis.LabelObs
import com.outbox.factcheck.analysis.MotionEvent
import com.outbox.factcheck.analysis.Scoring
import com.outbox.factcheck.analysis.Sensitivity
import com.outbox.factcheck.analysis.Variant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoringTest {
    private fun face(l: Float, t: Float, size: Float = 0.1f, v: Variant = Variant.ORIGINAL, eyes: Float? = 0.9f) =
        FaceObs(Box(l, t, l + size, t + size), v, eyesOpen = eyes)

    private fun score(f: FrameObs) = Scoring.scoreFile(listOf(f)).score
    private fun codes(f: FrameObs) = Scoring.scoreFile(listOf(f)).reasons.map { it.code }

    @Test fun emptyFrameScoresZero() {
        assertEquals(0, score(FrameObs(null)))
    }

    @Test fun anyFaceFlagsOnParanoidAndSuspicious() {
        val s = score(FrameObs(null, faces = listOf(face(0.4f, 0.4f))))
        assertTrue(s >= Sensitivity.PARANOID.threshold)
        assertTrue(s >= Sensitivity.SUSPICIOUS.threshold)
        assertTrue(s < Sensitivity.CAREFUL.threshold)
    }

    @Test fun twoFacesFlagOnCareful() {
        val s = score(FrameObs(null, faces = listOf(face(0.1f, 0.4f), face(0.8f, 0.4f))))
        assertTrue(s >= Sensitivity.CAREFUL.threshold)
    }

    @Test fun touchingFacesFlagEvenOnRelaxed() {
        val f = FrameObs(null, faces = listOf(face(0.40f, 0.40f), face(0.48f, 0.42f)))
        assertTrue("touching" in codes(f))
        assertTrue(score(f) >= Sensitivity.RELAXED.threshold)
    }

    @Test fun closeFacesWithEyesClosedGetsExtraFlag() {
        val f = FrameObs(null, faces = listOf(face(0.40f, 0.40f, eyes = 0.1f), face(0.52f, 0.40f, eyes = 0.1f)))
        assertTrue("eyes_closed" in codes(f))
    }

    @Test fun sameFaceFromManyVariantsCountsOnce() {
        val f = FrameObs(null, faces = listOf(
            face(0.40f, 0.40f, v = Variant.ORIGINAL),
            face(0.405f, 0.40f, v = Variant.BRIGHTENED),
            face(0.40f, 0.405f, v = Variant.SHARPENED)
        ))
        assertEquals(1, Scoring.mergeFaces(f.faces).size)
        assertFalse("touching" in codes(f))
    }

    @Test fun faceOnlyVisibleWhenBrightenedIsCalledOut() {
        val f = FrameObs(null, faces = listOf(face(0.3f, 0.3f, v = Variant.BRIGHTENED), face(0.3f, 0.3f, v = Variant.NIGHT)))
        assertTrue("dark_face" in codes(f))
    }

    @Test fun faceOnlyInZoomTilesIsCalledOut() {
        val f = FrameObs(null, faces = listOf(face(0.7f, 0.1f, size = 0.02f, v = Variant.TILE_3X3)))
        assertTrue("small_face" in codes(f))
    }

    @Test fun faceOnlyWhenRotatedIsCalledOut() {
        val f = FrameObs(null, faces = listOf(face(0.5f, 0.6f, v = Variant.ROTATED_90)))
        assertTrue("angled_face" in codes(f))
    }

    @Test fun bodyWithoutFaceIsFlaggedAsTurnedAway() {
        val f = FrameObs(null, bodies = listOf(BodyObs(Box(0.2f, 0.1f, 0.5f, 0.9f), Variant.ORIGINAL, 0.8f)))
        assertTrue("faceless" in codes(f))
        assertTrue(score(f) >= Sensitivity.SUSPICIOUS.threshold)
    }

    @Test fun silhouetteAloneFlagsOnParanoid() {
        val f = FrameObs(null, personCoverage = 0.05f)
        assertTrue(score(f) >= Sensitivity.PARANOID.threshold)
    }

    @Test fun faintSilhouetteAloneDoesNotFlagButHelps() {
        val f = FrameObs(null, personCoverage = 0.01f)
        assertTrue(score(f) < Sensitivity.PARANOID.threshold)
    }

    @Test fun lowConfidenceLabelsIgnored() {
        val f = FrameObs(null, labels = listOf(LabelObs("Hand", 0.2f)))
        assertEquals(0, Scoring.scoreFile(listOf(f), labelThreshold = 0.35f).score)
    }

    @Test fun personLabelFlagsOnParanoid() {
        val f = FrameObs(null, labels = listOf(LabelObs("Hand", 0.6f)))
        assertTrue(Scoring.scoreFile(listOf(f), labelThreshold = 0.35f).score >= Sensitivity.PARANOID.threshold)
    }

    @Test fun privateSettingAloneIsNotEnough() {
        val f = FrameObs(null, labels = listOf(LabelObs("Bed", 0.9f)))
        assertTrue(score(f) < Sensitivity.PARANOID.threshold)
    }

    @Test fun motionInStillVideoFlags() {
        val r = Scoring.scoreFile(listOf(FrameObs(0), FrameObs(1000)), motion = listOf(MotionEvent(5000, 0.2f)))
        assertTrue(r.score >= Sensitivity.SUSPICIOUS.threshold)
    }

    @Test fun repeatedSignalsBoostScore() {
        val frames = (0 until 6).map { FrameObs(it * 1000L, faces = listOf(face(0.4f, 0.4f))) }
        val one = Scoring.scoreFile(frames.take(1)).score
        val many = Scoring.scoreFile(frames).score
        assertTrue(many > one)
    }

    @Test fun scoreIsCappedAt100() {
        val f = FrameObs(null,
            faces = listOf(face(0.4f, 0.4f, eyes = 0.1f), face(0.47f, 0.4f, eyes = 0.1f), face(0.1f, 0.1f), face(0.8f, 0.8f)),
            bodies = listOf(BodyObs(Box(0.1f, 0.1f, 0.5f, 0.9f), Variant.ORIGINAL, 0.9f), BodyObs(Box(0.55f, 0.1f, 0.95f, 0.9f), Variant.ORIGINAL, 0.9f)),
            personCoverage = 0.4f,
            labels = listOf(LabelObs("Bed", 0.9f), LabelObs("Love", 0.9f))
        )
        assertEquals(100, score(f))
    }

    @Test fun thresholdsAreOrdered() {
        val t = Sensitivity.values().map { it.threshold }
        assertEquals(t.sorted(), t)
    }
}
