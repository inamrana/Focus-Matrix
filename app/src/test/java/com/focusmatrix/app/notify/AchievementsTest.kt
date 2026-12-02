package com.focusmatrix.app.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementsTest {

    private val hour = 3_600L

    @Test
    fun targetReached_onlyByTheSessionThatCrossesIt() {
        // 2h30 before + a 50 min session crosses a 3h target.
        val crossed = Achievements.evaluate(listOf(1, 2, 3), 2 * hour + 30 * 60 + 50 * 60, 50 * 60, 180, 1)
        assertTrue(crossed.targetReached)
        // Already over the target before this session: no second notification.
        val after = Achievements.evaluate(listOf(1, 2, 3, 4), 4 * hour, 25 * 60, 180, 1)
        assertFalse(after.targetReached)
        // Still under the target.
        assertFalse(Achievements.evaluate(listOf(1), hour, hour, 180, 1).targetReached)
    }

    @Test
    fun streak_isAnnouncedOnTheFirstSessionOfTheDay_fromTwoDays() {
        assertEquals(5, Achievements.evaluate(listOf(1), 1_500, 1_500, 180, 5).streakKept)
        assertNull(Achievements.evaluate(listOf(1, 2), 3_000, 1_500, 180, 5).streakKept)
        assertNull(Achievements.evaluate(listOf(1), 1_500, 1_500, 180, 1).streakKept)
    }

    @Test
    fun zeroTarget_neverCountsAsReached() {
        assertFalse(Achievements.evaluate(listOf(1), hour, hour, 0, 1).targetReached)
    }
}
