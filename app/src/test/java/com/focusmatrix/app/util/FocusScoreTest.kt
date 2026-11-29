package com.focusmatrix.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focus rating: 100 − 6 per pickup − 1 per 30 s away − up to 40 for not reaching the target. */
class FocusScoreTest {

    @Test
    fun perfectSession_scores100() {
        assertEquals(100, FocusScore.compute(50, 50 * 60L, pickups = 0, secondsAway = 0))
    }

    @Test
    fun eachPickupCostsSixPoints() {
        assertEquals(94, FocusScore.compute(50, 50 * 60L, pickups = 1, secondsAway = 0))
        assertEquals(82, FocusScore.compute(50, 50 * 60L, pickups = 3, secondsAway = 0))
    }

    @Test
    fun timeAwayCountsInWhole30SecondSteps() {
        assertEquals(100, FocusScore.compute(50, 50 * 60L, pickups = 0, secondsAway = 29))
        assertEquals(99, FocusScore.compute(50, 50 * 60L, pickups = 0, secondsAway = 30))
        assertEquals(96, FocusScore.compute(50, 50 * 60L, pickups = 0, secondsAway = 125))
    }

    @Test
    fun shortfallScalesWithTheMissingShare() {
        assertEquals(60, FocusScore.compute(50, 0, pickups = 0, secondsAway = 0))
        assertEquals(90, FocusScore.compute(40, 30 * 60L, pickups = 0, secondsAway = 0))
    }

    @Test
    fun overtimeDoesNotEarnExtraPoints() {
        assertEquals(100, FocusScore.compute(25, 60 * 60L, pickups = 0, secondsAway = 0))
    }

    @Test
    fun scoreIsClampedTo0Through100_evenForBadInput() {
        assertEquals(0, FocusScore.compute(50, 0, pickups = 30, secondsAway = 3_600))
        val zeroTarget = FocusScore.compute(0, 0, pickups = 0, secondsAway = 0)
        assertTrue(zeroTarget in 0..100)
    }

    @Test
    fun labelBands() {
        assertEquals("Excellent session", FocusScore.label(90))
        assertEquals("Strong session", FocusScore.label(89))
        assertEquals("Strong session", FocusScore.label(75))
        assertEquals("Decent session", FocusScore.label(55))
        assertEquals("Distracted session", FocusScore.label(54))
    }
}
