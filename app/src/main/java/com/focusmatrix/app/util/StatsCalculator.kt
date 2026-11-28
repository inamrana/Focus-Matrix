package com.focusmatrix.app.util

import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Pure aggregation functions over session rows (kept free of Android types so they're unit-testable). */
object StatsCalculator {

    enum class Range(val days: Int) { WEEK(7), MONTH(28), ALL_TIME(0) }

    data class PeriodTotals(
        val focusedSeconds: Long,
        val sessions: Int,
        val pickups: Int,
        val avgScore: Int
    ) {
        val pickupsPerSession: Double get() = if (sessions == 0) 0.0 else pickups.toDouble() / sessions
    }

    data class Bar(val label: String, val hours: Double, val isCurrent: Boolean)

    data class BestWindow(val startHour: Int, val avgScore: Int) {
        /** "4–6 PM", or "11 AM–1 PM" when the window crosses noon/midnight. */
        val label: String
            get() {
                val end = startHour + 2
                return if ((startHour % 24 < 12) == (end % 24 < 12) && end % 24 != 0) {
                    "${hour12(startHour)}–${hourLabel(end)}"
                } else {
                    "${hourLabel(startHour)}–${hourLabel(end)}"
                }
            }
    }

    data class SubjectShare(val subject: String, val seconds: Long, val fraction: Double)

    data class ReasonCount(val reason: String, val count: Int)

    const val NO_REASON = "Not given"

    /**
     * Distractions inside [bounds] grouped by the reason picked on the Distraction screen,
     * most common first. Pickups with no reason count as [NO_REASON].
     */
    fun reasonCounts(distractions: List<DistractionEntity>, bounds: Pair<Long, Long>): List<ReasonCount> =
        distractions
            .filter { it.occurredAt >= bounds.first && it.occurredAt < bounds.second }
            .groupingBy { it.reason?.trim()?.takeIf(String::isNotEmpty) ?: NO_REASON }
            .eachCount()
            .map { (reason, count) -> ReasonCount(reason, count) }
            .sortedWith(compareByDescending<ReasonCount> { it.count }.thenBy { it.reason })

    fun totals(items: List<SessionSummary>): PeriodTotals = PeriodTotals(
        focusedSeconds = items.sumOf { it.session.focusedSeconds },
        sessions = items.size,
        pickups = items.sumOf { it.pickupCount },
        avgScore = if (items.isEmpty()) 0 else items.map { it.session.focusScore }.average().toInt()
    )

    /** [from, to) bounds of the current period for [range]; ALL_TIME starts at 0. */
    fun currentBounds(range: Range, now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val end = TimeFormat.addDays(TimeFormat.startOfDay(now), 1)
        return if (range == Range.ALL_TIME) 0L to end
        else TimeFormat.addDays(end, -range.days) to end
    }

    /** Bounds of the period just before the current one, or null for ALL_TIME. */
    fun previousBounds(range: Range, now: Long = System.currentTimeMillis()): Pair<Long, Long>? {
        if (range == Range.ALL_TIME) return null
        val (from, _) = currentBounds(range, now)
        return TimeFormat.addDays(from, -range.days) to from
    }

    fun inRange(items: List<SessionSummary>, bounds: Pair<Long, Long>): List<SessionSummary> =
        items.filter { it.session.startTime >= bounds.first && it.session.startTime < bounds.second }

    /** Percent change of [current] vs [previous], or null if there's nothing to compare against. */
    fun percentChange(current: Long, previous: Long): Int? =
        if (previous <= 0L) null else (((current - previous) * 100.0) / previous).toInt()

    /**
     * Bars for the chart: 7 daily bars for WEEK, 4 weekly bars for MONTH,
     * and the last 6 calendar months for ALL_TIME.
     */
    fun bars(range: Range, items: List<SessionSummary>, now: Long = System.currentTimeMillis()): List<Bar> {
        val today = TimeFormat.startOfDay(now)
        return when (range) {
            Range.WEEK -> (6 downTo 0).map { back ->
                val start = TimeFormat.addDays(today, -back)
                val end = TimeFormat.addDays(start, 1)
                Bar(
                    label = dayLetter(start),
                    hours = hoursBetween(items, start, end),
                    isCurrent = back == 0
                )
            }
            Range.MONTH -> (3 downTo 0).map { back ->
                val end = TimeFormat.addDays(today, 1 - back * 7)
                val start = TimeFormat.addDays(end, -7)
                Bar(
                    label = SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(start)),
                    hours = hoursBetween(items, start, end),
                    isCurrent = back == 0
                )
            }
            Range.ALL_TIME -> (5 downTo 0).map { back ->
                val cal = Calendar.getInstance().apply {
                    timeInMillis = today
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, -back)
                }
                val start = cal.timeInMillis
                cal.add(Calendar.MONTH, 1)
                val end = cal.timeInMillis
                Bar(
                    label = SimpleDateFormat("MMM", Locale.getDefault()).format(Date(start)),
                    hours = hoursBetween(items, start, end),
                    isCurrent = back == 0
                )
            }
        }
    }

    /** The 2-hour window (by session start time) with the highest average focus score. */
    fun bestWindow(items: List<SessionSummary>): BestWindow? {
        if (items.isEmpty()) return null
        val cal = Calendar.getInstance()
        return items
            .groupBy {
                cal.timeInMillis = it.session.startTime
                (cal.get(Calendar.HOUR_OF_DAY) / 2) * 2
            }
            .map { (hour, list) -> BestWindow(hour, list.map { it.session.focusScore }.average().toInt()) }
            .maxWithOrNull(compareBy<BestWindow> { it.avgScore }.thenBy { it.startHour })
    }

    fun subjectShares(items: List<SessionSummary>): List<SubjectShare> {
        val total = items.sumOf { it.session.focusedSeconds }
        if (total <= 0L) return emptyList()
        return items.groupBy { it.session.subject }
            .map { (subject, list) ->
                val secs = list.sumOf { it.session.focusedSeconds }
                SubjectShare(subject, secs, secs.toDouble() / total)
            }
            .sortedByDescending { it.seconds }
    }

    /**
     * Consecutive days (ending today, or yesterday if nothing is logged yet today)
     * that contain at least one session.
     */
    fun streakDays(sessionStarts: List<Long>, now: Long = System.currentTimeMillis()): Int {
        if (sessionStarts.isEmpty()) return 0
        val days = sessionStarts.map { TimeFormat.dayIndex(it) }.toSet()
        var day = TimeFormat.dayIndex(now)
        if (day !in days) day -= 1
        var streak = 0
        while (day in days) {
            streak++
            day--
        }
        return streak
    }

    private fun hoursBetween(items: List<SessionSummary>, from: Long, to: Long): Double =
        items.filter { it.session.startTime in from until to }
            .sumOf { it.session.focusedSeconds } / 3600.0

    private fun dayLetter(millis: Long): String =
        SimpleDateFormat("EEEEE", Locale.getDefault()).format(Date(millis))

    private fun hour12(hour24: Int): Int {
        val h = hour24 % 24
        return if (h % 12 == 0) 12 else h % 12
    }

    private fun hourLabel(hour24: Int): String =
        "${hour12(hour24)} ${if (hour24 % 24 < 12) "AM" else "PM"}"
}
