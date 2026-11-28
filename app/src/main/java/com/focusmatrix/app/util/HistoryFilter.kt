package com.focusmatrix.app.util

import com.focusmatrix.app.data.local.entity.SessionSummary

/** Filters chosen with the chips on the History screen; applied on top of the text search. */
data class HistoryFilter(
    val subject: String? = null,
    val date: DateRange = DateRange.ANY,
    val rating: Rating = Rating.ANY
) {
    enum class DateRange(val label: String) {
        ANY("Any time"), TODAY("Today"), LAST_7_DAYS("Last 7 days"), LAST_30_DAYS("Last 30 days")
    }

    /** Focus score bands, matching the colours used on the session cards. */
    enum class Rating(val label: String, val range: IntRange) {
        ANY("Any rating", 0..100),
        HIGH("80 and up", 80..100),
        MEDIUM("60 – 79", 60..79),
        LOW("Below 60", 0..59)
    }

    val isActive: Boolean get() = subject != null || date != DateRange.ANY || rating != Rating.ANY

    fun matches(s: SessionSummary, now: Long = System.currentTimeMillis()): Boolean {
        if (subject != null && !s.session.subject.equals(subject, ignoreCase = true)) return false
        if (s.session.focusScore !in rating.range) return false
        val from = when (date) {
            DateRange.ANY -> return true
            DateRange.TODAY -> TimeFormat.startOfDay(now)
            DateRange.LAST_7_DAYS -> TimeFormat.addDays(TimeFormat.startOfDay(now), -6)
            DateRange.LAST_30_DAYS -> TimeFormat.addDays(TimeFormat.startOfDay(now), -29)
        }
        return s.session.startTime >= from
    }

    fun apply(items: List<SessionSummary>, now: Long = System.currentTimeMillis()): List<SessionSummary> =
        if (!isActive) items else items.filter { matches(it, now) }
}
