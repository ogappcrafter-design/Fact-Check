package com.outbox.factcheck

import com.outbox.factcheck.analysis.Box
import com.outbox.factcheck.analysis.ImageOps
import com.outbox.factcheck.analysis.Timeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TimelineTest {
    private fun still(t: Long, seed: Int = 0, luma: Float = 0.4f): Timeline.Thumb {
        val r = Random(seed)
        return Timeline.Thumb(t, FloatArray(48 * 27) { luma + r.nextFloat() * 0.005f }, luma)
    }

    private fun withPerson(t: Long): Timeline.Thumb {
        val px = FloatArray(48 * 27) { 0.4f }
        for (y in 5..22) for (x in 10..20) px[y * 48 + x] = 0.9f
        return Timeline.Thumb(t, px, 0.45f)
    }

    @Test fun stillFootageHasNoMotion() {
        val thumbs = (0 until 30).map { still(it * 1000L, it) }
        assertTrue(Timeline.motion(thumbs, paranoid = true).isEmpty())
    }

    @Test fun someoneWalkingIntoAStillShotIsCaught() {
        val thumbs = (0 until 30).map { if (it == 14) withPerson(it * 1000L) else still(it * 1000L, it) }
        val events = Timeline.motion(thumbs, paranoid = true)
        assertTrue(events.isNotEmpty())
        assertTrue(events.any { it.timeMs == 14000L })
    }

    @Test fun constantlyMovingCameraIsNotFlaggedAsMotion() {
        val thumbs = (0 until 30).map { i -> Timeline.Thumb(i * 1000L, FloatArray(48 * 27) { Random(i * 31 + it).nextFloat() }, 0.5f) }
        assertTrue(Timeline.motion(thumbs, paranoid = true).isEmpty())
    }

    @Test fun lightsOnIsCaught() {
        val thumbs = (0 until 10).map { still(it * 1000L, it, luma = if (it < 5) 0.05f else 0.6f) }
        val ev = Timeline.lighting(thumbs)
        assertEquals(1, ev.size)
        assertEquals(5000L, ev[0].timeMs)
    }

    @Test fun refineWindowsCoverAroundSignals() {
        val times = Timeline.refineWindows(listOf(10_000L), 60_000L, 1000L, 200L)
        assertEquals(9000L, times.first())
        assertEquals(11000L, times.last())
        assertEquals(11, times.size)
    }

    @Test fun refineWindowsClampToVideo() {
        val times = Timeline.refineWindows(listOf(100L), 500L, 1000L, 200L)
        assertTrue(times.all { it in 0L..500L })
    }

    @Test fun rotationMappingRoundTrips() {
        val b = Box(0.1f, 0.2f, 0.3f, 0.5f)
        // A box found in a 90°-rotated image, mapped back, then re-rotated by 270 then mapped back with 270 must be self-consistent.
        val back90 = ImageOps.unrotate(b, 90)
        val back270 = ImageOps.unrotate(back90, 270)
        val twice180 = ImageOps.unrotate(ImageOps.unrotate(b, 180), 180)
        assertBox(b, twice180)
        // 90 then 270 is identity on the coordinate transform
        assertBox(b, ImageOps.unrotate(ImageOps.unrotate(b, 270), 90))
        assertTrue(back270.width > 0 && back270.height > 0)
    }

    @Test fun rotation90MapsCornerCorrectly() {
        // Top-left corner of a 90° clockwise-rotated image is the bottom-left corner of the original.
        val inRotated = Box(0f, 0f, 0.1f, 0.1f)
        val orig = ImageOps.unrotate(inRotated, 90)
        assertEquals(0f, orig.left, 1e-5f)
        assertEquals(1f, orig.bottom, 1e-5f)
    }

    private fun assertBox(a: Box, b: Box) {
        assertEquals(a.left, b.left, 1e-5f); assertEquals(a.top, b.top, 1e-5f)
        assertEquals(a.right, b.right, 1e-5f); assertEquals(a.bottom, b.bottom, 1e-5f)
    }
}
