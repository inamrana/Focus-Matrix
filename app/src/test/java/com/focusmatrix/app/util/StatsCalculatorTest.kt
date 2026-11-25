package com.focusmatrix.app.util

import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsCalculatorTest {

    private val now = TimeFormat.startOfDay() + 15 * 3_600_000L // today 3 PM

    private fun summary(
        daysAgo: Int,
        hour: Int = 10,
        minutes: Int = 50,
        score: Int = 80,
        pickups: Int = 0,
        subject: String = "DSA"
    ): SessionSummary {
        val start = TimeFormat.addDays(TimeFormat.startOfDay(now), -daysAgo) + hour * 3_600_000L
        return SessionSummary(
            SessionEntity(
                subject = subject,
                startTime = start,
                endTime = start + minutes * 60_000L,
                targetMinutes = minutes,
                focusedSeconds = minutes * 60L,
                focusScore = score
            ),
            pickupCount = pickups,
            photoCount = 0
        )
    }

    @Test
    fun streak_countsConsecutiveDaysEndingToday() {
        val starts = listOf(0, 1, 2, 4).map { summary(it).session.startTime }
        assertEquals(3, StatsCalculator.streakDays(starts, now))
    }

    @Test
    fun streak_stillCountsIfNothingLoggedYetToday() {
        val starts = listOf(1, 2).map { summary(it).session.startTime }
        assertEquals(2, StatsCalculator.streakDays(starts, now))
    }

    @Test
    fun streak_zeroWhenEmpty() {
        assertEquals(0, StatsCalculator.streakDays(emptyList(), now))
    }

    @Test
    fun totals_averagesScoreAndPickups() {
        val t = StatsCalculator.totals(listOf(summary(0, score = 90, pickups = 1), summary(1, score = 70, pickups = 3)))
        assertEquals(2, t.sessions)
        assertEquals(80, t.avgScore)
        assertEquals(2.0, t.pickupsPerSession, 0.001)
        assertEquals(100 * 60L, t.focusedSeconds)
    }

    @Test
    fun weekBars_haveSevenDaysWithTodayLast() {
        val bars = StatsCalculator.bars(StatsCalculator.Range.WEEK, listOf(summary(0, minutes = 90)), now)
        assertEquals(7, bars.size)
        assertEquals(1.5, bars.last().hours, 0.001)
        assertEquals(true, bars.last().isCurrent)
    }

    @Test
    fun percentChange_nullWithoutPreviousData() {
        assertNull(StatsCalculator.percentChange(100, 0))
        assertEquals(50, StatsCalculator.percentChange(150, 100))
    }

    @Test
    fun subjectShares_sortedBySize() {
        val shares = StatsCalculator.subjectShares(
            listOf(summary(0, minutes = 30, subject = "A"), summary(1, minutes = 90, subject = "B"))
        )
        assertEquals("B", shares.first().subject)
        assertEquals(0.75, shares.first().fraction, 0.001)
    }

    @Test
    fun bestWindow_picksHighestAverage() {
        val best = StatsCalculator.bestWindow(
            listOf(summary(0, hour = 9, score = 60), summary(1, hour = 16, score = 95), summary(2, hour = 17, score = 89))
        )
        assertEquals(16, best?.startHour)
        assertEquals(92, best?.avgScore)
        assertEquals("4–6 PM", best?.label)
        assertEquals("10 AM–12 PM", StatsCalculator.BestWindow(10, 0).label)
        assertEquals("10 PM–12 AM", StatsCalculator.BestWindow(22, 0).label)
    }

    @Test
    fun duration_dropsZeroMinutes() {
        assertEquals("3h", TimeFormat.duration(3 * 3600L))
        assertEquals("2h 15m", TimeFormat.duration(2 * 3600L + 15 * 60))
        assertEquals("50m", TimeFormat.duration(50 * 60L))
    }

    @Test
    fun focusScore_penalisesPickupsAndShortfall() {
        assertEquals(100, FocusScore.compute(50, 50 * 60L, 0, 0))
        assertEquals(88, FocusScore.compute(50, 50 * 60L, 2, 0))
        assertEquals(80, FocusScore.compute(50, 25 * 60L, 0, 0))
        assertEquals(0, FocusScore.compute(50, 0, 20, 600))
    }
}
