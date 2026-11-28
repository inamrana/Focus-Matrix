package com.focusmatrix.app.util

import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryFilterTest {

    private val now = TimeFormat.startOfDay() + 15 * 3_600_000L // today 3 PM

    private fun summary(daysAgo: Int, subject: String = "DSA", score: Int = 80): SessionSummary {
        val start = TimeFormat.addDays(TimeFormat.startOfDay(now), -daysAgo) + 10 * 3_600_000L
        return SessionSummary(
            SessionEntity(
                subject = subject, startTime = start, endTime = start + 3_000_000L,
                targetMinutes = 50, focusedSeconds = 3_000L, focusScore = score
            ),
            pickupCount = 0, photoCount = 0
        )
    }

    private val sessions = listOf(
        summary(0, "DSA", 92),
        summary(3, "Calculus", 65),
        summary(10, "dsa", 40),
        summary(45, "CS-4039 Mobile", 81)
    )

    @Test
    fun defaultFilter_keepsEverything() {
        val f = HistoryFilter()
        assertFalse(f.isActive)
        assertEquals(sessions, f.apply(sessions, now))
    }

    @Test
    fun subject_matchesIgnoringCase() {
        val result = HistoryFilter(subject = "DSA").apply(sessions, now)
        assertEquals(listOf(92, 40), result.map { it.session.focusScore })
    }

    @Test
    fun dateRanges_countWholeDaysBack() {
        fun count(r: HistoryFilter.DateRange) = HistoryFilter(date = r).apply(sessions, now).size
        assertEquals(1, count(HistoryFilter.DateRange.TODAY))
        assertEquals(2, count(HistoryFilter.DateRange.LAST_7_DAYS))
        assertEquals(3, count(HistoryFilter.DateRange.LAST_30_DAYS))
    }

    @Test
    fun ratingBands_areInclusive() {
        fun scores(r: HistoryFilter.Rating) = HistoryFilter(rating = r).apply(sessions, now).map { it.session.focusScore }
        assertEquals(listOf(92, 81), scores(HistoryFilter.Rating.HIGH))
        assertEquals(listOf(65), scores(HistoryFilter.Rating.MEDIUM))
        assertEquals(listOf(40), scores(HistoryFilter.Rating.LOW))
        assertTrue(80 in HistoryFilter.Rating.HIGH.range && 79 in HistoryFilter.Rating.MEDIUM.range)
    }

    @Test
    fun filtersCombine() {
        val f = HistoryFilter(subject = "dsa", date = HistoryFilter.DateRange.LAST_30_DAYS, rating = HistoryFilter.Rating.LOW)
        assertTrue(f.isActive)
        assertEquals(listOf(40), f.apply(sessions, now).map { it.session.focusScore })
    }
}
