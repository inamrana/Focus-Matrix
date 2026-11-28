package com.focusmatrix.app.util

import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.notify.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Planner form rules, reminder timing and the Stats "why you picked up" breakdown. */
class PlannerLogicTest {

    private val today = TimeFormat.startOfDay()
    private fun at(dayOffset: Int, hour: Int, minute: Int = 0) =
        BlockInput.combine(TimeFormat.addDays(today, dayOffset), hour, minute)

    private val min = 60_000L

    // ---------------------------------------------------------------- BlockInput

    @Test
    fun validate_requiresSubjectAndSensibleLength() {
        val now = at(0, 12)
        assertEquals("Enter a subject", BlockInput.validate("  ", at(0, 16), 50, now, timeChanged = true))
        assertNotNull(BlockInput.validate("DSA", at(0, 16), 2, now, timeChanged = true))
        assertNotNull(BlockInput.validate("DSA", at(0, 16), 300, now, timeChanged = true))
        assertNull(BlockInput.validate("DSA", at(0, 16), 50, now, timeChanged = true))
    }

    @Test
    fun validate_pastTimeOnlyRejectedWhenTheTimeWasChanged() {
        val now = at(0, 18)
        assertNotNull(BlockInput.validate("DSA", at(0, 16), 50, now, timeChanged = true))
        // Renaming a block that already happened is fine.
        assertNull(BlockInput.validate("DSA", at(0, 16), 50, now, timeChanged = false))
    }

    @Test
    fun title_fallsBackToSubject() {
        assertEquals("DSA", BlockInput.title("   ", " DSA "))
        assertEquals("Graphs", BlockInput.title(" Graphs ", "DSA"))
    }

    @Test
    fun defaultStart_isNextHalfHourAtLeast15MinutesAway() {
        assertEquals(at(0, 14, 30), BlockInput.defaultStart(today, at(0, 14, 10)))
        assertEquals(at(0, 15, 0), BlockInput.defaultStart(today, at(0, 14, 20)))
        assertEquals(at(0, 14, 30), BlockInput.defaultStart(today, at(0, 14, 15)))
    }

    @Test
    fun defaultStart_otherDaysUse4pm() {
        assertEquals(at(2, 16), BlockInput.defaultStart(TimeFormat.addDays(today, 2), at(0, 9)))
    }

    // ---------------------------------------------------------------- ReminderScheduler

    @Test
    fun trigger_isTenMinutesBeforeStart() {
        val start = at(1, 16)
        assertEquals(start - 10 * min, ReminderScheduler.triggerAt(start, at(0, 9)))
    }

    @Test
    fun trigger_firesSoonWhenInsideTheLeadWindow_andNeverAfterStart() {
        val now = at(0, 15, 55)
        val start = at(0, 16)
        assertEquals(now + 1_000L, ReminderScheduler.triggerAt(start, now))
        assertNull(ReminderScheduler.triggerAt(start, start))
        assertNull(ReminderScheduler.triggerAt(start, start + min))
    }

    @Test
    fun streakCheck_isTonightOrTomorrowAt8pm() {
        assertEquals(at(0, 20), ReminderScheduler.nextStreakCheck(at(0, 9)))
        assertEquals(at(1, 20), ReminderScheduler.nextStreakCheck(at(0, 20)))
        assertEquals(at(1, 20), ReminderScheduler.nextStreakCheck(at(0, 22)))
        assertEquals(20, Calendar.getInstance().apply { timeInMillis = ReminderScheduler.nextStreakCheck(at(0, 21)) }
            .get(Calendar.HOUR_OF_DAY))
    }

    // ---------------------------------------------------------------- Stats reasons

    private fun distraction(occurredAt: Long, reason: String?) = DistractionEntity(
        sessionId = 1, offsetSeconds = 0, occurredAt = occurredAt, type = DistractionType.PICKUP,
        zBefore = -9.8f, zAfter = 9.8f, motionPeak = 3f, proximityNearBefore = true, proximityNearAfter = false,
        reason = reason
    )

    @Test
    fun reasonCounts_groupsSortsAndRespectsBounds() {
        val bounds = at(0, 0) to at(1, 0)
        val list = listOf(
            distraction(at(0, 9), "Call"),
            distraction(at(0, 10), "Notification"),
            distraction(at(0, 11), "Notification"),
            distraction(at(0, 12), null),
            distraction(at(0, 13), "  "),
            distraction(at(-1, 13), "Call") // yesterday: outside the bounds
        )
        val counts = StatsCalculator.reasonCounts(list, bounds)
        assertEquals(
            listOf("Not given" to 2, "Notification" to 2, "Call" to 1),
            counts.map { it.reason to it.count }
        )
    }
}
