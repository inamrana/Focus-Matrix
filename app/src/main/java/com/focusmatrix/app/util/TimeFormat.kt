package com.focusmatrix.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Formatting and day-boundary helpers shared by all screens. */
object TimeFormat {

    private val time = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dayHeader = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    private val fullDay = SimpleDateFormat("EEEE, d MMM", Locale.getDefault())

    fun time(millis: Long): String = time.format(Date(millis))

    fun timeRange(start: Long, end: Long): String = "${time(start)} – ${time(end)}"

    fun dayHeader(millis: Long): String = dayHeader.format(Date(millis))

    fun fullDay(millis: Long): String = fullDay.format(Date(millis))

    /** "Today", "Yesterday" or "Thu, 12 Nov". */
    fun relativeDay(millis: Long, now: Long = System.currentTimeMillis()): String {
        val diff = dayIndex(now) - dayIndex(millis)
        return when (diff) {
            0L -> "Today"
            1L -> "Yesterday"
            else -> dayHeader(millis)
        }
    }

    /** "2h 15m", "3h", "50m", "0m". */
    fun duration(seconds: Long): String {
        val totalMin = seconds / 60
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m == 0L -> "${h}h"
            h > 0 -> "${h}h ${m}m"
            else -> "${m}m"
        }
    }

    /** "32:14" style clock for an offset in seconds. */
    fun clock(seconds: Long): String = String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)

    fun greeting(now: Long = System.currentTimeMillis()): String {
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    fun startOfDay(millis: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun addDays(millis: Long, days: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = millis
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis

    /** Days since epoch in the local time zone, so DST/offsets don't break grouping. */
    fun dayIndex(millis: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val offset = cal.get(Calendar.ZONE_OFFSET) + cal.get(Calendar.DST_OFFSET)
        return Math.floorDiv(millis + offset, 86_400_000L)
    }
}
