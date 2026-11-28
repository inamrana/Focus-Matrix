package com.focusmatrix.app.util

import java.util.Calendar

/** Validation and defaults for the Planner's add / edit block form (no Android types, so unit-testable). */
object BlockInput {

    val DURATIONS = listOf(25, 45, 50, 90)
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 240

    /** Error to show under the form, or null when the block can be saved. */
    fun validate(subject: String, startTime: Long, durationMinutes: Int, now: Long, timeChanged: Boolean): String? = when {
        subject.isBlank() -> "Enter a subject"
        durationMinutes !in MIN_MINUTES..MAX_MINUTES -> "Length must be $MIN_MINUTES–$MAX_MINUTES minutes"
        // Existing blocks in the past can still be renamed; only a new or moved time must be ahead.
        timeChanged && startTime <= now -> "Pick a start time later than now"
        else -> null
    }

    /** The title shown in lists: what the user typed, or the subject when left empty. */
    fun title(title: String, subject: String): String = title.trim().ifEmpty { subject.trim() }

    /**
     * Start time offered for a new block on [day]: the next half hour at least 15 minutes away
     * when [day] is today, otherwise 4:00 PM that day.
     */
    fun defaultStart(day: Long, now: Long): Long {
        if (TimeFormat.dayIndex(day) != TimeFormat.dayIndex(now)) {
            return Calendar.getInstance().apply {
                timeInMillis = TimeFormat.startOfDay(day)
                set(Calendar.HOUR_OF_DAY, 16)
            }.timeInMillis
        }
        val halfHour = 30 * 60_000L
        val earliest = now + 15 * 60_000L
        return ((earliest + halfHour - 1) / halfHour) * halfHour
    }

    /** [day]'s date with the hour and minute of [time]. */
    fun combine(day: Long, hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        timeInMillis = TimeFormat.startOfDay(day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }.timeInMillis
}
