package com.focusmatrix.app.sensor

import com.focusmatrix.app.data.local.entity.DistractionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipDetectorTest {

    private fun r(t: Long, z: Float = -9.8f, motion: Float = 0.05f, near: Boolean? = true) =
        SensorReading(z = z, motion = motion, near = near, proximityCm = if (near == true) 0f else 5f, timestampMs = t)

    /** Feeds face-down readings every 100 ms until the detector reports stable. */
    private fun FlipDetector.layDown(start: Long = 0): Long {
        var t = start
        while (!isFaceDown) {
            onReading(r(t))
            t += 100
        }
        return t
    }

    @Test
    fun faceDown_requiresHoldTime() {
        val d = FlipDetector()
        assertNull(d.onReading(r(0)))
        assertNull(d.onReading(r(1_000)))
        assertTrue(d.onReading(r(1_500)) is DetectorEvent.FaceDownStable)
        assertTrue(d.isFaceDown)
    }

    @Test
    fun faceUp_neverStarts() {
        val d = FlipDetector()
        for (t in 0L..5_000L step 100) assertNull(d.onReading(r(t, z = 9.8f, near = false)))
        assertFalse(d.isFaceDown)
    }

    @Test
    fun uncoveredProximity_blocksFaceDown() {
        val d = FlipDetector()
        for (t in 0L..3_000L step 100) d.onReading(r(t, near = false))
        assertFalse(d.isFaceDown)
    }

    @Test
    fun noProximitySensor_usesZAxisOnly() {
        val d = FlipDetector()
        for (t in 0L..2_000L step 100) d.onReading(r(t, near = null))
        assertTrue(d.isFaceDown)
    }

    @Test
    fun unknownProximityAfterStart_doesNotCountAsUncovered() {
        val d = FlipDetector()
        d.markFaceDown(r(0))
        for (t in 500L..3_000L step 100) assertNull(d.onReading(r(t, near = null)))
        assertTrue(d.isFaceDown)
    }

    @Test
    fun movementResetsHoldTimer() {
        val d = FlipDetector()
        d.onReading(r(0))
        d.onReading(r(1_000, motion = 3f))
        assertNull(d.onReading(r(1_600)))
        assertFalse(d.isFaceDown)
    }

    @Test
    fun flipFaceUp_isLoggedAsFlip() {
        val d = FlipDetector()
        val t = d.layDown()
        val e = d.onReading(r(t + 1_000, z = 4.12f, motion = 0.5f, near = false)) as DetectorEvent.Distracted
        assertEquals(DistractionType.FLIP_FACE_UP, e.type)
        assertEquals(-9.8f, e.zBefore, 0.1f)
        assertEquals(4.12f, e.zAfter, 0.01f)
        assertTrue(e.nearBefore)
        assertFalse(e.nearAfter)
        assertFalse(d.isFaceDown)
    }

    @Test
    fun motionSpike_isLoggedAsPickup() {
        val d = FlipDetector(FlipDetector.Config(motionThreshold = 1.5f))
        val t = d.layDown()
        val e = d.onReading(r(t + 1_000, z = -9.5f, motion = 2.8f)) as DetectorEvent.Distracted
        assertEquals(DistractionType.PICKUP, e.type)
        assertEquals(2.8f, e.motionPeak, 0.01f)
        assertTrue(e.motionExceeded)
    }

    @Test
    fun smallBumpBelowSensitivity_isIgnored() {
        val d = FlipDetector(FlipDetector.Config(motionThreshold = 2.0f))
        val t = d.layDown()
        assertNull(d.onReading(r(t + 1_000, motion = 1.2f)))
        assertTrue(d.isFaceDown)
    }

    @Test
    fun settleWindow_ignoresSpikeRightAfterLandingButNotLift() {
        val d = FlipDetector()
        val t = d.layDown()
        assertNull(d.onReading(r(t + 50, motion = 2.5f)))
        assertTrue(d.onReading(r(t + 100, z = 2f)) is DetectorEvent.Distracted)
    }

    @Test
    fun afterDistraction_faceDownAgainResumes() {
        val d = FlipDetector()
        var t = d.layDown()
        d.onReading(r(t + 500, z = 5f, near = false))
        t += 1_000
        var resumed = false
        while (t < 10_000 && !resumed) {
            resumed = d.onReading(r(t)) is DetectorEvent.FaceDownStable
            t += 100
        }
        assertTrue(resumed)
    }
}
